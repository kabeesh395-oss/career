import crypto from 'crypto';
import { getDatabase } from '../db/database.js';

export interface CareerReadinessResult {
  readinessScore: number;
  marketDemandRating: 'High' | 'Very High' | 'Moderate' | 'Not assessed';
  roleRequirementsSummary: string;
  skillGaps: Array<{
    skillName: string;
    category: string;
    requiredLevel: number;
    currentLevel: number;
    gapScore: number;
    priority: 'high' | 'medium' | 'low';
    recommendation: string;
  }>;
  modelUsed: string;
}

export interface RoadmapItemData {
  title: string;
  skill: string;
  whyItMatters: string;
  learningObjective: string;
  practiceSuggestion: string;
  interviewRelevance: string;
  description: string;
  category: string;
  estimatedHours: number;
  orderIndex: number;
}

export interface RoadmapPhase {
  phaseNumber: number;
  phaseTitle: string;
  items: RoadmapItemData[];
}

export interface GeneratedRoadmap {
  title: string;
  targetRole: string;
  summary: string;
  phases: RoadmapPhase[];
  modelUsed: string;
}

export interface ResumeAnalysisOutput {
  overallScore: number;
  impactScore: number;
  brevityScore: number;
  styleScore: number;
  skillsDetected: string[];
  strengths: string[];
  weaknesses: string[];
  recommendations: string[];
  modelUsed: string;
}

export interface InterviewQuestionItem {
  questionNumber: number;
  questionText: string;
  category: string;
  difficulty: string;
  idealRubric: string;
}

export interface AnswerEvaluationOutput {
  score: number;
  clarityScore: number;
  technicalScore: number;
  feedback: string;
  suggestedImprovement: string;
  modelUsed: string;
}

// Role Skill Matrices for deterministic evaluation
const ROLE_SKILL_REQUIREMENTS: Record<string, Array<{ skill: string; category: string; requiredLevel: number; weight: number }>> = {
  'Full Stack Engineer': [
    { skill: 'TypeScript', category: 'Programming Languages', requiredLevel: 4, weight: 1.5 },
    { skill: 'React', category: 'Frontend', requiredLevel: 4, weight: 1.5 },
    { skill: 'Node.js', category: 'Backend', requiredLevel: 4, weight: 1.5 },
    { skill: 'PostgreSQL', category: 'Databases', requiredLevel: 3, weight: 1.3 },
    { skill: 'RESTful API Architecture', category: 'Backend', requiredLevel: 4, weight: 1.2 },
    { skill: 'Docker & Containerization', category: 'DevOps & Cloud', requiredLevel: 3, weight: 1.1 },
    { skill: 'System Design & Scalability', category: 'Security & Architecture', requiredLevel: 3, weight: 1.4 }
  ],
  'Frontend Engineer': [
    { skill: 'TypeScript', category: 'Programming Languages', requiredLevel: 5, weight: 1.6 },
    { skill: 'React', category: 'Frontend', requiredLevel: 5, weight: 1.8 },
    { skill: 'Next.js', category: 'Frontend', requiredLevel: 4, weight: 1.4 },
    { skill: 'Tailwind CSS / Modern CSS', category: 'Frontend', requiredLevel: 4, weight: 1.3 },
    { skill: 'Web Performance Optimization', category: 'Frontend', requiredLevel: 4, weight: 1.5 },
    { skill: 'Automated Testing (TDD/E2E)', category: 'Security & Architecture', requiredLevel: 3, weight: 1.2 }
  ],
  'Backend Engineer': [
    { skill: 'Go', category: 'Programming Languages', requiredLevel: 4, weight: 1.4 },
    { skill: 'Node.js', category: 'Backend', requiredLevel: 4, weight: 1.4 },
    { skill: 'PostgreSQL', category: 'Databases', requiredLevel: 5, weight: 1.7 },
    { skill: 'Redis Caching & Pub/Sub', category: 'Databases', requiredLevel: 4, weight: 1.5 },
    { skill: 'Microservices & Distributed Systems', category: 'Backend', requiredLevel: 4, weight: 1.6 },
    { skill: 'System Design & Scalability', category: 'Security & Architecture', requiredLevel: 4, weight: 1.7 },
    { skill: 'Docker & Containerization', category: 'DevOps & Cloud', requiredLevel: 4, weight: 1.3 }
  ],
  'AI / Machine Learning Engineer': [
    { skill: 'Python', category: 'Programming Languages', requiredLevel: 5, weight: 1.8 },
    { skill: 'LLM Prompting & Function Calling', category: 'AI & Machine Learning', requiredLevel: 4, weight: 1.7 },
    { skill: 'RAG (Retrieval Augmented Generation)', category: 'AI & Machine Learning', requiredLevel: 4, weight: 1.6 },
    { skill: 'Vector Databases (Pinecone/pgvector)', category: 'AI & Machine Learning', requiredLevel: 4, weight: 1.5 },
    { skill: 'PyTorch / ML Fundamentals', category: 'AI & Machine Learning', requiredLevel: 3, weight: 1.4 },
    { skill: 'PostgreSQL', category: 'Databases', requiredLevel: 3, weight: 1.2 }
  ],
  'DevOps / Cloud Architect': [
    { skill: 'AWS Cloud Architecture', category: 'DevOps & Cloud', requiredLevel: 5, weight: 1.8 },
    { skill: 'Kubernetes', category: 'DevOps & Cloud', requiredLevel: 4, weight: 1.7 },
    { skill: 'Docker & Containerization', category: 'DevOps & Cloud', requiredLevel: 5, weight: 1.6 },
    { skill: 'CI/CD Pipelines (GitHub Actions)', category: 'DevOps & Cloud', requiredLevel: 4, weight: 1.5 },
    { skill: 'Terraform (IaC)', category: 'DevOps & Cloud', requiredLevel: 4, weight: 1.5 },
    { skill: 'OAuth2 / JWT & Identity Security', category: 'Security & Architecture', requiredLevel: 4, weight: 1.4 }
  ]
};

function isValidGeminiReadinessResult(value: unknown): value is {
  readinessScore: number;
  roleRequirementsSummary?: string;
  skillGaps: Array<{
    skillName: string;
    category: string;
    requiredLevel: number;
    currentLevel: number;
    gapScore: number;
    priority: 'high' | 'medium' | 'low';
    recommendation: string;
  }>;
} {
  if (!value || typeof value !== 'object') return false;
  const candidate = value as Record<string, unknown>;
  if (typeof candidate.readinessScore !== 'number' || !Number.isFinite(candidate.readinessScore)) return false;
  if (!Array.isArray(candidate.skillGaps) || candidate.skillGaps.length > 50) return false;
  return candidate.skillGaps.every((gap: unknown) => {
    if (!gap || typeof gap !== 'object') return false;
    const item = gap as Record<string, unknown>;
    return typeof item.skillName === 'string' && item.skillName.trim().length > 0
      && typeof item.category === 'string' && item.category.trim().length > 0
      && typeof item.requiredLevel === 'number' && Number.isFinite(item.requiredLevel) && item.requiredLevel >= 0 && item.requiredLevel <= 5
      && typeof item.currentLevel === 'number' && Number.isFinite(item.currentLevel) && item.currentLevel >= 0 && item.currentLevel <= 5
      && typeof item.gapScore === 'number' && Number.isFinite(item.gapScore) && item.gapScore >= 0 && item.gapScore <= 5
      && (item.priority === 'high' || item.priority === 'medium' || item.priority === 'low')
      && typeof item.recommendation === 'string' && item.recommendation.trim().length > 0;
  });
}

export class AIService {
  public static normalizeExperienceYears(value: unknown): number {
    const years = Number(value);
    return Number.isFinite(years) && years >= 0 ? years : 0;
  }

  private static getApiKey(): string {
    return process.env.GEMINI_API_KEY?.trim() || '';
  }

  public static getModelName(): string {
    return process.env.GEMINI_MODEL?.trim() || 'gemini-3.5-flash';
  }

  /**
   * Real Google Gemini API request using supported model with timeout and validation.
   */
  private static async callGemini(prompt: string, systemPrompt?: string): Promise<string | null> {
    const key = this.getApiKey();
    if (!key) return null;

    const controller = new AbortController();
    const timeout = setTimeout(() => controller.abort(), 12000);
    const model = this.getModelName();

    try {
      const response = await fetch(
        `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(model)}:generateContent`,
        {
          method: 'POST',
          headers: { 'Content-Type': 'application/json', 'x-goog-api-key': key },
          body: JSON.stringify({
            contents: [{ role: 'user', parts: [{ text: prompt }] }],
            systemInstruction: systemPrompt ? { parts: [{ text: systemPrompt }] } : undefined,
            generationConfig: {
              temperature: 0.2,
              maxOutputTokens: 2048,
              responseMimeType: 'application/json'
            }
          }),
          signal: controller.signal
        }
      );

      if (!response.ok) {
        console.warn(`[AIService] Gemini API error ${response.status}: ${response.statusText}`);
        return null;
      }

      const data = await response.json();
      const text = data?.candidates?.[0]?.content?.parts?.[0]?.text;
      return text ? text.trim() : null;
    } catch (err: any) {
      console.warn(`[AIService] Gemini API network/timeout error: ${err.message}`);
      return null;
    } finally {
      clearTimeout(timeout);
    }
  }

  public static async analyzeCareerReadinessAndGaps(
    userSkills: Array<{ name: string; proficiency_level: number }>,
    targetRole: string,
    experienceYears: number = 0
  ): Promise<CareerReadinessResult> {
    // Attempt real Gemini API if configured
    if (this.getApiKey()) {
      try {
        const prompt = `Analyze career readiness for role "${targetRole}" with ${experienceYears} years experience. User skills: ${JSON.stringify(userSkills)}. Return JSON matching: {"readinessScore": number, "marketDemandRating": "High"|"Very High"|"Moderate", "roleRequirementsSummary": string, "skillGaps": [{"skillName": string, "category": string, "requiredLevel": number, "currentLevel": number, "gapScore": number, "priority": "high"|"medium"|"low", "recommendation": string}]}`;
        const rawJson = await this.callGemini(prompt, "You are an expert tech career advisor. Provide strict JSON analysis.");
        if (rawJson) {
          const parsed = JSON.parse(rawJson);
          if (isValidGeminiReadinessResult(parsed)) {
            return {
              readinessScore: Math.min(100, Math.max(0, parsed.readinessScore)),
              marketDemandRating: 'Not assessed',
              roleRequirementsSummary: typeof parsed.roleRequirementsSummary === 'string' && parsed.roleRequirementsSummary.trim()
                ? parsed.roleRequirementsSummary
                : `AI assessment calibrated for ${targetRole}.`,
              skillGaps: parsed.skillGaps,
              modelUsed: this.getModelName()
            };
          }
        }
      } catch (err) {
        console.warn('[AIService] Failed to parse Gemini response for readiness, falling back to deterministic engine.');
      }
    }

    // Honest deterministic calculation
    const roleReqs = ROLE_SKILL_REQUIREMENTS[targetRole] || ROLE_SKILL_REQUIREMENTS['Full Stack Engineer'];
    
    let totalScoreWeight = 0;
    let earnedScoreWeight = 0;
    const skillGaps: CareerReadinessResult['skillGaps'] = [];

    for (const req of roleReqs) {
      const userSkill = userSkills.find(s => s.name.toLowerCase() === req.skill.toLowerCase());
      const currentLevel = userSkill ? userSkill.proficiency_level : 0;
      const gap = Math.max(0, req.requiredLevel - currentLevel);

      totalScoreWeight += req.requiredLevel * req.weight;
      earnedScoreWeight += currentLevel * req.weight;

      if (gap > 0) {
        const priority = gap >= 3 ? 'high' : gap === 2 ? 'medium' : 'low';
        skillGaps.push({
          skillName: req.skill,
          category: req.category,
          requiredLevel: req.requiredLevel,
          currentLevel,
          gapScore: gap,
          priority,
          recommendation: `Target Level ${req.requiredLevel}: Complete project-based implementations emphasizing ${req.skill} architecture and best practices.`
        });
      }
    }

    // Base readiness calculation with experience modifier
    const rawRatio = totalScoreWeight > 0 ? (earnedScoreWeight / totalScoreWeight) : 0.5;
    const expBoost = Math.min(15, experienceYears * 3);
    const readinessScore = Math.min(100, Math.max(10, Math.round(rawRatio * 85 + expBoost)));

    return {
      readinessScore,
      marketDemandRating: 'Not assessed',
      roleRequirementsSummary: `Evaluation calibrated against production expectations for ${targetRole}. Identified ${skillGaps.length} target skill areas for elevation.`,
      skillGaps,
      modelUsed: 'careerpilot-deterministic-engine-v1'
    };
  }

  public static async generatePersonalizedRoadmap(
    targetRole: string,
    skillGaps: Array<{ skillName: string; requiredLevel: number; currentLevel: number; priority: string }>
  ): Promise<GeneratedRoadmap> {
    const phases: RoadmapPhase[] = [];

    // Phase 1: Core Foundation & High Priority Skill Gaps
    const highGaps = skillGaps.filter(g => g.priority === 'high');
    const medGaps = skillGaps.filter(g => g.priority === 'medium');
    const lowGaps = skillGaps.filter(g => g.priority === 'low');

    const phase1Items: RoadmapItemData[] = [
      {
        title: 'Master Core Language Paradigms & Type Safety',
        skill: targetRole.includes('Android') ? 'Kotlin' : targetRole.includes('AI') ? 'Python' : 'TypeScript',
        whyItMatters: 'Fundamental language mastery directly dictates code quality, testability, and runtime robustness under production concurrency.',
        learningObjective: 'Understand asynchronous execution model, type variance/generics, memory management, and idiomatic concurrency primitives.',
        practiceSuggestion: 'Implement a zero-dependency async task pool with error propagation and cancellation support.',
        interviewRelevance: 'Common live-coding filter: testing ability to reason about memory, types, and asynchronous lifecycles.',
        description: 'Deepen understanding of asynchronous runtime internals, generics, and architectural patterns.',
        category: 'Skill Mastery',
        estimatedHours: 12,
        orderIndex: 1
      },
      ...highGaps.map((g, idx) => ({
        title: `Deep Dive: ${g.skillName} (Current: L${g.currentLevel} → Target: L${g.requiredLevel})`,
        skill: g.skillName,
        whyItMatters: `High priority deficit for ${targetRole}. Production roles require autonomous capability at Level ${g.requiredLevel}.`,
        learningObjective: `Advance proficiency from foundational usage to architectural design and performance optimization in ${g.skillName}.`,
        practiceSuggestion: `Build an isolated service component or test harness exercising advanced ${g.skillName} features.`,
        interviewRelevance: `Direct technical interview scrutiny on ${g.skillName} internals, trade-offs, and failure recovery.`,
        description: `Implement hands-on production modules and unit tests mastering ${g.skillName}.`,
        category: 'Skill Mastery',
        estimatedHours: 16,
        orderIndex: idx + 2
      }))
    ];

    phases.push({
      phaseNumber: 1,
      phaseTitle: 'Foundation & High-Priority Skill Elevation',
      items: phase1Items
    });

    // Phase 2: Architecture, Microservices & Systems Design
    const phase2Items: RoadmapItemData[] = [
      ...medGaps.map((g, idx) => ({
        title: `Architecture Module: ${g.skillName}`,
        skill: g.skillName,
        whyItMatters: `Key mid-level requirement for ${targetRole} to support multi-service integration and system resilience.`,
        learningObjective: `Design and benchmark fault-tolerant workflows integrating ${g.skillName}.`,
        practiceSuggestion: `Integrate ${g.skillName} into an end-to-end service with logging, telemetry, and rate limiting.`,
        interviewRelevance: 'Evaluated during system design and architecture rounds regarding scaling and data consistency.',
        description: `Integrate ${g.skillName} into a real-world scalable distributed system.`,
        category: 'System Design',
        estimatedHours: 14,
        orderIndex: idx + 1
      })),
      {
        title: 'Design Resilient API Layer with Zero-Trust Security',
        skill: 'Security & Architecture',
        whyItMatters: 'Enterprise systems mandate strict boundary verification, token validation, and least-privilege access.',
        learningObjective: 'Implement defensive security layers including rate limiting, input sanitization, and structured audit logs.',
        practiceSuggestion: 'Build a secure authentication proxy handling token refresh, revocation, and role-based permissions.',
        interviewRelevance: 'Senior engineering interview staple: addressing OWASP Top 10, CSRF, and authorization leaks.',
        description: 'Implement JWT authentication, rate limiting, and structured validation pipelines.',
        category: 'System Design',
        estimatedHours: 10,
        orderIndex: medGaps.length + 1
      }
    ];

    phases.push({
      phaseNumber: 2,
      phaseTitle: 'Production System Architecture & Distributed Systems',
      items: phase2Items
    });

    // Phase 3: Real Portfolio Capstone & Production Delivery
    const phase3Items: RoadmapItemData[] = [
      ...lowGaps.map((g, idx) => ({
        title: `Optimization & Polish: ${g.skillName}`,
        skill: g.skillName,
        whyItMatters: `Refines your edge in ${targetRole} interviews by demonstrating performance profiling depth.`,
        learningObjective: `Measure latency, resource consumption, and throughput metrics for ${g.skillName}.`,
        practiceSuggestion: `Profile and optimize an existing workflow using flamegraphs and load testing tools.`,
        interviewRelevance: 'Distinguishes senior candidates who can articulate bottleneck mitigation with empirical data.',
        description: `Fine-tune performance metrics and benchmark ${g.skillName} workflows.`,
        category: 'Performance',
        estimatedHours: 8,
        orderIndex: idx + 1
      })),
      {
        title: `Build & Deploy Production Capstone for ${targetRole}`,
        skill: 'System Design & Scalability',
        whyItMatters: 'Demonstrates end-to-end execution capability with observable code, tests, and CI/CD automation.',
        learningObjective: 'Ship a production-grade application featuring clean architecture, containerization, and 80%+ test coverage.',
        practiceSuggestion: 'Deploy repository to cloud platform with automated pipeline, health checks, and documentation.',
        interviewRelevance: 'Serves as primary portfolio proof during hiring manager and technical lead reviews.',
        description: 'End-to-end repository with automated CI/CD, Docker deployment, and complete test suite.',
        category: 'Portfolio Project',
        estimatedHours: 25,
        orderIndex: lowGaps.length + 1
      },
      {
        title: 'Technical Interview Simulation & Live Rubric Scoring',
        skill: 'Interview Readiness',
        whyItMatters: 'Translates technical competency into concise, high-scoring verbal and whiteboard responses.',
        learningObjective: 'Practice structured STAR methodology and system design trade-off communication under time pressure.',
        practiceSuggestion: 'Complete 3 full-length mock interview rounds with real-time AI rubric evaluation.',
        interviewRelevance: 'Direct rehearsal for technical screening and executive interview stages.',
        description: 'Pass 3 consecutive mock technical and system design interview rounds with >80% score.',
        category: 'Interview Prep',
        estimatedHours: 6,
        orderIndex: lowGaps.length + 2
      }
    ];

    phases.push({
      phaseNumber: 3,
      phaseTitle: 'Portfolio Capstone & Interview Mastery',
      items: phase3Items
    });

    return {
      title: `${targetRole} Accelerated Career Trajectory`,
      targetRole,
      summary: `Tailored roadmap structured across 3 phases targeting ${skillGaps.length} identified gap areas with real milestone deliverables.`,
      phases,
      modelUsed: 'careerpilot-deterministic-engine-v1'
    };
  }

  public static async analyzeResumeAgainstRole(
    text: string,
    extractedSkills: string[],
    targetRole: string,
    wordCount: number,
    hasMetrics: boolean,
    hasEducation: boolean,
    hasExperience: boolean
  ): Promise<ResumeAnalysisOutput> {
    const roleReqs = ROLE_SKILL_REQUIREMENTS[targetRole] || ROLE_SKILL_REQUIREMENTS['Full Stack Engineer'];
    const requiredSkillNames = roleReqs.map(r => r.skill.toLowerCase());
    
    // Matched skills
    const matched = extractedSkills.filter(s => 
      requiredSkillNames.some(req => req.includes(s.toLowerCase()) || s.toLowerCase().includes(req))
    );

    const skillCoverage = requiredSkillNames.length > 0 ? (matched.length / requiredSkillNames.length) : 0.5;
    
    // Impact score based on quantifiable metrics
    const impactScore = hasMetrics ? 85 : 45;
    
    // Brevity score based on ideal resume word count (400-900 words)
    let brevityScore = 80;
    if (wordCount < 200) brevityScore = 40;
    else if (wordCount > 1200) brevityScore = 60;
    else if (wordCount >= 400 && wordCount <= 800) brevityScore = 95;

    // Style score based on structure
    let styleScore = 70;
    if (hasEducation) styleScore += 15;
    if (hasExperience) styleScore += 15;
    styleScore = Math.min(100, styleScore);

    const overallScore = Math.round(
      (skillCoverage * 40) + (impactScore * 0.25) + (brevityScore * 0.15) + (styleScore * 0.20)
    );

    const strengths: string[] = [];
    const weaknesses: string[] = [];
    const recommendations: string[] = [];

    if (matched.length > 0) {
      strengths.push(`Detected key core competencies for ${targetRole}: ${matched.slice(0, 4).join(', ')}.`);
    }
    if (hasMetrics) {
      strengths.push('Demonstrates quantifiable business results and performance metrics.');
    }
    if (hasExperience && hasEducation) {
      strengths.push('Clean chronological hierarchy between professional experience and academic background.');
    }

    const missingSkills = roleReqs.filter(r => 
      !extractedSkills.some(s => s.toLowerCase() === r.skill.toLowerCase())
    ).map(r => r.skill);

    if (missingSkills.length > 0) {
      weaknesses.push(`Missing high-demand target skills for ${targetRole}: ${missingSkills.slice(0, 3).join(', ')}.`);
      recommendations.push(`Incorporate hands-on projects highlighting ${missingSkills.slice(0, 3).join(', ')}.`);
    }

    if (!hasMetrics) {
      weaknesses.push('Bullet points lack quantifiable business metrics (e.g. latency reduced by X%, revenue increased by $Y).');
      recommendations.push('Rephrase impact statements using the X-Y-Z formula: "Accomplished [X], as measured by [Y], by doing [Z]".');
    }

    if (wordCount < 300) {
      recommendations.push('Expand technical project descriptions with architectural context and tech stacks used.');
    }

    return {
      overallScore: Math.max(20, Math.min(100, overallScore)),
      impactScore,
      brevityScore,
      styleScore,
      skillsDetected: extractedSkills,
      strengths,
      weaknesses,
      recommendations,
      modelUsed: 'careerpilot-deterministic-engine-v1'
    };
  }

  public static async generateInterviewQuestions(
    targetRole: string,
    difficulty: string = 'intermediate'
  ): Promise<InterviewQuestionItem[]> {
    const questionPool: Record<string, InterviewQuestionItem[]> = {
      'Full Stack Engineer': [
        {
          questionNumber: 1,
          questionText: 'How do you design a robust state synchronization layer between a React frontend and an Express/Node.js backend with optimistic UI updates?',
          category: 'Architecture & Fullstack',
          difficulty: 'intermediate',
          idealRubric: 'Expect discussion on client-side cache mutation, rollback on server error, idempotency keys, and reconciliation.'
        },
        {
          questionNumber: 2,
          questionText: 'Explain the difference between SQL database indexing strategies (B-Tree vs Hash) and how you optimize slow join queries under high read concurrency.',
          category: 'Databases & Performance',
          difficulty: 'advanced',
          idealRubric: 'Candidate should explain EXPLAIN ANALYZE, composite indexes, query plans, index selectivity, and connection pooling.'
        },
        {
          questionNumber: 3,
          questionText: 'How do you prevent security vulnerabilities like XSS, CSRF, and SQL Injection in a modern TypeScript web application?',
          category: 'Security & Auth',
          difficulty: 'intermediate',
          idealRubric: 'Mentions parameterized SQL queries, CSP headers, HttpOnly SameSite cookies, input sanitization, and output encoding.'
        },
        {
          questionNumber: 4,
          questionText: 'Describe how you structure a CI/CD pipeline using Docker and GitHub Actions for zero-downtime deployment.',
          category: 'DevOps & CI/CD',
          difficulty: 'intermediate',
          idealRubric: 'Mentions lint/test stages, multi-stage Docker builds, image tagging, blue-green or rolling deployments, and health check validation.'
        },
        {
          questionNumber: 5,
          questionText: 'How would you architect a real-time collaborative notification service handling 100,000 active concurrent WebSocket connections?',
          category: 'Distributed Systems',
          difficulty: 'advanced',
          idealRubric: 'Mentions Redis Pub/Sub or Kafka broker, horizontal WebSocket server scaling, sticky sessions or stateless connection manager, and backpressure.'
        }
      ]
    };

    const questions = questionPool[targetRole] || questionPool['Full Stack Engineer'];
    return questions;
  }

  public static async evaluateInterviewAnswer(
    questionText: string,
    answerText: string,
    category: string,
    difficulty: string
  ): Promise<AnswerEvaluationOutput> {
    const words = answerText.trim().split(/\s+/).filter(Boolean);
    const wordCount = words.length;

    if (wordCount < 10) {
      return {
        score: 30,
        clarityScore: 35,
        technicalScore: 25,
        feedback: 'The submitted answer is too brief. Elaborate with technical trade-offs, architecture decisions, and real implementation details.',
        suggestedImprovement: 'Structure your response using the STAR (Situation, Task, Action, Result) format or explicitly address edge cases and system constraints.',
        modelUsed: 'careerpilot-deterministic-nlp-v1'
      };
    }

    // Heuristic keyword evaluation
    const technicalKeywords = [
      'index', 'cache', 'latency', 'concurrency', 'idempotency', 'rollback', 'transaction', 
      'query', 'security', 'scalability', 'stateless', 'redis', 'postgres', 'docker', 'token', 'async'
    ];

    const matchedKeywords = technicalKeywords.filter(k => 
      answerText.toLowerCase().includes(k)
    );

    let technicalScore = Math.min(95, 50 + (matchedKeywords.length * 8));
    let clarityScore = wordCount >= 40 && wordCount <= 200 ? 88 : wordCount > 200 ? 80 : 65;

    const overallScore = Math.round((technicalScore * 0.6) + (clarityScore * 0.4));

    let feedback = `Clear technical articulation. Identified ${matchedKeywords.length} core architectural concepts (${matchedKeywords.slice(0, 3).join(', ')}).`;
    let improvement = 'To achieve a top-tier rating, quantify real-world failure scenarios and provide specific metrics on latency/throughput trade-offs.';

    if (matchedKeywords.length < 2) {
      feedback = 'Good foundation, but lacks deeper technical depth and specific terminology.';
      improvement = 'Incorporate concrete tools, algorithmic complexities (Big-O), and architectural patterns into your explanation.';
    }

    return {
      score: overallScore,
      clarityScore,
      technicalScore,
      feedback,
      suggestedImprovement: improvement,
      modelUsed: 'careerpilot-deterministic-engine-v1'
    };
  }
}
