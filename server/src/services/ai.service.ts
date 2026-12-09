import crypto from 'crypto';
import { getDatabase } from '../db/database.js';

export interface CareerReadinessResult {
  assessmentAvailable: boolean;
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
  ],
  'Cloud Infrastructure Engineer': [
    { skill: 'AWS Cloud Architecture', category: 'DevOps & Cloud', requiredLevel: 4, weight: 1.6 },
    { skill: 'Linux Administration', category: 'Infrastructure', requiredLevel: 4, weight: 1.4 },
    { skill: 'Networking & DNS', category: 'Infrastructure', requiredLevel: 4, weight: 1.4 },
    { skill: 'Terraform (IaC)', category: 'DevOps & Cloud', requiredLevel: 4, weight: 1.6 },
    { skill: 'Kubernetes', category: 'DevOps & Cloud', requiredLevel: 3, weight: 1.3 },
    { skill: 'Docker & Containerization', category: 'DevOps & Cloud', requiredLevel: 3, weight: 1.2 },
    { skill: 'CI/CD Pipelines (GitHub Actions)', category: 'DevOps & Cloud', requiredLevel: 3, weight: 1.2 },
    { skill: 'Observability & Monitoring', category: 'Infrastructure', requiredLevel: 3, weight: 1.1 },
    { skill: 'Cloud IAM & Security', category: 'Security & Architecture', requiredLevel: 4, weight: 1.4 }
  ]
};

export class AIService {
  public static normalizeExperienceYears(value: unknown): number {
    const years = Number(value);
    return Number.isFinite(years) && years >= 0 ? years : 0;
  }

  private static getApiKey(): string {
    const key = process.env.GEMINI_API_KEY?.trim() || '';
    if (!key || /^your[_ -]?gemini[_ -]?api[_ -]?key/i.test(key)) return '';
    return key;
  }

  public static getModelName(): string {
    return process.env.GEMINI_MODEL?.trim() || 'gemini-2.5-flash';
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
    const requestUrl = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(model)}:generateContent`;
    const requestBody = JSON.stringify({
      contents: [{ role: 'user', parts: [{ text: prompt }] }],
      systemInstruction: systemPrompt ? { parts: [{ text: systemPrompt }] } : undefined,
      generationConfig: {
        temperature: 0.2,
        maxOutputTokens: 2048,
        responseMimeType: 'application/json'
      }
    });

    try {
      // Retry only transient provider failures. The overall timeout bounds all attempts.
      for (let attempt = 0; attempt < 3; attempt += 1) {
        const response = await fetch(requestUrl, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json', 'x-goog-api-key': key },
          body: requestBody,
          signal: controller.signal
        });

        if (response.ok) {
          const data = await response.json();
          const text = data?.candidates?.[0]?.content?.parts?.[0]?.text;
          return typeof text === 'string' && text.trim() ? text.trim() : null;
        }

        const retryable = response.status === 429 || response.status === 500
          || response.status === 502 || response.status === 503 || response.status === 504;
        if (!retryable || attempt === 2 || controller.signal.aborted) {
          console.warn(`[AIService] Gemini API request failed with status ${response.status}.`);
          return null;
        }

        const retryAfterHeader = response.headers.get('retry-after');
        const retryAfter = retryAfterHeader === null ? Number.NaN : Number(retryAfterHeader);
        const delayMs = Number.isFinite(retryAfter) && retryAfter >= 0
          ? Math.min(1000, retryAfter * 1000)
          : 200 * (attempt + 1);
        await new Promise<void>((resolve, reject) => {
          const retryTimer = setTimeout(resolve, delayMs);
          controller.signal.addEventListener('abort', () => {
            clearTimeout(retryTimer);
            reject(new Error('Gemini request timed out.'));
          }, { once: true });
        });
      }
      return null;
    } catch (err: any) {
      console.warn(`[AIService] Gemini request failed or timed out: ${err?.name === 'AbortError' ? 'timeout' : 'network error'}.`);
      return null;
    } finally {
      clearTimeout(timeout);
    }
  }

  public static async verifyGeminiConnectivity(): Promise<{ configured: boolean; reachable: boolean; model: string; latencyMs: number | null; message: string }> {
    const model = this.getModelName();
    if (!this.getApiKey()) {
      return { configured: false, reachable: false, model, latencyMs: null, message: 'GEMINI_API_KEY is not configured on the server.' };
    }
    const startedAt = Date.now();
    const raw = await this.callGemini(
      'Return exactly this JSON object: {"status":"ok"}',
      'Connectivity probe only. Return the JSON object {"status":"ok"} and no other content.'
    );
    let reachable = false;
    if (raw) {
      try { reachable = JSON.parse(raw).status === 'ok'; } catch { reachable = false; }
    }
    return {
      configured: true,
      reachable,
      model,
      latencyMs: Date.now() - startedAt,
      message: reachable ? 'Gemini returned a valid connectivity response.' : 'Gemini is configured but did not return a valid connectivity response.'
    };
  }
  public static getSupportedRoles(): string[] {
    return Object.keys(ROLE_SKILL_REQUIREMENTS);
  }

  public static async analyzeCareerReadinessAndGaps(
    userSkills: Array<{ name: string; proficiency_level: number }>,
    targetRole: string,
    experienceYears: number = 0
  ): Promise<CareerReadinessResult> {
    const normalizedRole = targetRole.trim();
    const roleReqs = ROLE_SKILL_REQUIREMENTS[normalizedRole];
    if (!roleReqs) {
      return {
        assessmentAvailable: false,
        readinessScore: 0,
        marketDemandRating: 'Not assessed',
        roleRequirementsSummary: normalizedRole
          ? `No configured Career Hub benchmark exists for "${normalizedRole}". No readiness score or skill gaps were generated. Choose a supported role benchmark to continue.`
          : 'Choose a target role before generating a readiness assessment.',
        skillGaps: [],
        modelUsed: 'unassessed-no-role-benchmark'
      };
    }

    let totalScoreWeight = 0;
    let earnedScoreWeight = 0;
    const skillGaps: CareerReadinessResult['skillGaps'] = [];
    let hasRoleSkillEvidence = false;

    for (const requirement of roleReqs) {
      const userSkill = userSkills.find(skill => skill.name.trim().toLowerCase() === requirement.skill.toLowerCase());
      const rawLevel = Number(userSkill?.proficiency_level ?? 0);
      const currentLevel = Number.isFinite(rawLevel) ? Math.max(0, Math.min(5, Math.round(rawLevel))) : 0;
      const gap = Math.max(0, requirement.requiredLevel - currentLevel);

      totalScoreWeight += requirement.requiredLevel * requirement.weight;
      earnedScoreWeight += Math.min(requirement.requiredLevel, currentLevel) * requirement.weight;
      if (currentLevel > 0) hasRoleSkillEvidence = true;

      if (gap > 0) {
        const priority = gap >= 3 ? 'high' : gap === 2 ? 'medium' : 'low';
        skillGaps.push({
          skillName: requirement.skill,
          category: requirement.category,
          requiredLevel: requirement.requiredLevel,
          currentLevel,
          gapScore: gap,
          priority,
          recommendation: `Target Level ${requirement.requiredLevel}: Add a real project or assessment demonstrating ${requirement.skill}; update proficiency only when supported by evidence.`
        });
      }
    }

    // An empty skills profile is not assigned an artificial 50% baseline.
    // Self-reported experience contributes only after at least one role skill is recorded.
    const rawRatio = totalScoreWeight > 0 ? earnedScoreWeight / totalScoreWeight : 0;
    const normalizedExperience = this.normalizeExperienceYears(experienceYears);
    const experienceBoost = hasRoleSkillEvidence ? Math.min(15, normalizedExperience * 3) : 0;
    const readinessScore = Math.min(100, Math.max(0, Math.round(rawRatio * 85 + experienceBoost)));
    const deterministicSummary = hasRoleSkillEvidence
      ? `Deterministic comparison against Career Hub's configured ${normalizedRole} skill matrix. ${roleReqs.length - skillGaps.length} of ${roleReqs.length} role competencies meet their configured proficiency level. Market demand is not assessed.`
      : `No role-relevant skills are saved yet. Readiness is 0 until you add skill evidence; ${skillGaps.length} gaps are measured against Career Hub's configured ${normalizedRole} matrix. Market demand is not assessed.`;

    // Gemini may explain the configured matrix, but never supplies the numeric
    // score or skill-gap facts. Those remain grounded in persisted user skills.
    if (this.getApiKey()) {
      try {
        const prompt = `Summarize this deterministic career skill comparison in 1-2 concise sentences. Role: ${normalizedRole}. Configured requirements: ${JSON.stringify(roleReqs.map(({ skill, requiredLevel, category }) => ({ skill, requiredLevel, category })))}. Recorded user skill levels: ${JSON.stringify(userSkills)}. Deterministic gaps: ${JSON.stringify(skillGaps)}. Do not invent skills, proficiency levels, achievements, market demand, salary data, hiring claims or percentages. Return JSON with one string property: roleRequirementsSummary.`;
        const raw = await this.callGemini(prompt, 'You explain only the supplied role matrix and recorded evidence. Do not add external market facts or unsupported claims.');
        if (raw) {
          const parsed = JSON.parse(raw) as { roleRequirementsSummary?: unknown };
          const summary = typeof parsed.roleRequirementsSummary === 'string' ? parsed.roleRequirementsSummary.trim() : '';
          const unsupportedClaim = /[0-9$%]|\b(market demand|salary|compensation|hiring rate|employment rate|guaranteed)\b/i.test(summary);
          if (summary.length >= 30 && summary.length <= 500 && !unsupportedClaim) {
            return {
              assessmentAvailable: true,
              readinessScore,
              marketDemandRating: 'Not assessed',
              roleRequirementsSummary: summary,
              skillGaps,
              modelUsed: `${this.getModelName()} (deterministic score and skill gaps)`
            };
          }
        }
      } catch {
        console.warn('[AIService] Gemini explanation unavailable; retaining deterministic readiness evidence.');
      }
    }

    return {
      assessmentAvailable: true,
      readinessScore,
      marketDemandRating: 'Not assessed',
      roleRequirementsSummary: deterministicSummary,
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
    type QuestionSeed = { questionText: string; category: string; idealRubric: string };
    const levels = ['junior', 'intermediate', 'advanced', 'expert'];
    const level = levels.includes(difficulty) ? difficulty : 'intermediate';

    const fullStackBanks: Record<string, QuestionSeed[]> = {
      junior: [
        { questionText: 'In a small React application, how would you display data returned by a Node.js API and show loading or error states?', category: 'Frontend Fundamentals', idealRubric: 'Expect component state, request lifecycle, loading/error handling, and clear user feedback.' },
        { questionText: 'Explain what an HTTP GET request does and how an Express route can return JSON to a browser.', category: 'Web Fundamentals', idealRubric: 'Expect request/response basics, route handlers, status codes, and JSON serialization.' },
        { questionText: 'A React button appears not to update the screen after a click. How would you investigate?', category: 'Debugging', idealRubric: 'Expect event wiring, state updates, console errors, rendering, and a minimal reproduction.' },
        { questionText: 'What is the difference between a SQL table, a row, and a primary key? Give a practical example.', category: 'Databases', idealRubric: 'Expect accurate relational concepts and a simple user/order example.' },
        { questionText: 'How would you use Git branches and a pull request when making your first change to a shared application?', category: 'Team Practices', idealRubric: 'Expect an isolated branch, small commits, tests, review, and no direct default-branch edits.' }
      ],
      intermediate: [
        { questionText: 'How do you design robust state synchronization between a React frontend and an Express backend with optimistic UI updates?', category: 'Architecture & Fullstack', idealRubric: 'Expect client cache mutation, rollback on server error, idempotency keys, and reconciliation.' },
        { questionText: 'How do you prevent XSS, CSRF, and SQL injection in a TypeScript web application?', category: 'Security & Auth', idealRubric: 'Expect parameterized SQL, output encoding, CSP, secure session design, and validated inputs.' },
        { questionText: 'Describe a CI pipeline for a React and Node.js application and which checks must pass before merge.', category: 'DevOps & CI/CD', idealRubric: 'Expect lint/type checks, unit/integration tests, production build, secret scanning, and review.' },
        { questionText: 'A dashboard endpoint becomes slow after the user table grows. How would you investigate and improve it?', category: 'Databases & Performance', idealRubric: 'Expect query plans, indexes, pagination, N+1 detection, and measurement.' },
        { questionText: 'How would you test a REST endpoint that creates a record and must not create duplicates when a client retries?', category: 'API Reliability', idealRubric: 'Expect schema validation, idempotency, transaction boundaries, unique constraints, and retry tests.' }
      ],
      advanced: [
        { questionText: 'Explain SQL B-Tree versus Hash indexes and how you optimize slow joins under high read concurrency.', category: 'Databases & Performance', idealRubric: 'Expect EXPLAIN ANALYZE, composite indexes, query plans, selectivity, and connection pooling.' },
        { questionText: 'How would you architect a real-time collaborative notification service handling 100,000 concurrent WebSocket connections?', category: 'Distributed Systems', idealRubric: 'Expect broker/pub-sub, horizontal scaling, backpressure, connection lifecycle, and observability.' },
        { questionText: 'A write succeeds in the database but the API times out before the client receives the response. How do you prevent duplicates?', category: 'Distributed Systems', idealRubric: 'Expect idempotency keys, transaction semantics, retry-safe APIs, and reconciliation.' },
        { questionText: 'How would you design authorization for multi-tenant data so one customer cannot access another customer records?', category: 'Security & Auth', idealRubric: 'Expect user-scoped queries, authorization middleware, tenant isolation tests, and least privilege.' },
        { questionText: 'A background job queue experiences retries and partial failures. How do you make processing reliable?', category: 'Reliability Engineering', idealRubric: 'Expect idempotent workers, bounded retries, dead-letter handling, leases, and metrics.' }
      ],
      expert: [
        { questionText: 'You own architecture for a multi-team SaaS platform. How would you set technical standards without blocking delivery?', category: 'Architecture Leadership', idealRubric: 'Expect architecture principles, decision records, paved roads, ownership boundaries, and feedback.' },
        { questionText: 'How would you prioritize reliability, security, performance, and feature delivery when engineering capacity is constrained?', category: 'Technical Strategy', idealRubric: 'Expect risk-based prioritization, measurable SLOs, incident data, and transparent trade-offs.' },
        { questionText: 'Describe how you would lead a response to a cross-region outage affecting authentication and customer data access.', category: 'Incident Leadership', idealRubric: 'Expect incident command, containment, communication, recovery, evidence preservation, and postmortem actions.' },
        { questionText: 'How would you decide whether to split a monolith into services, and how would you reduce migration risk?', category: 'Platform Architecture', idealRubric: 'Expect domain boundaries, operational costs, incremental migration, and rollback strategy.' },
        { questionText: 'How do you build an engineering review culture that catches security and reliability defects early?', category: 'Engineering Leadership', idealRubric: 'Expect threat modeling, automated checks, ownership, blameless review, and learning metrics.' }
      ]
    };

    const genericBanks: Record<string, QuestionSeed[]> = {
      junior: [
        { questionText: 'Describe a coursework, personal, or practice project related to ' + targetRole + '. What did you build and learn?', category: 'Role Readiness', idealRubric: 'Expect personal contribution, problem statement, learning, and honest scope.' },
        { questionText: 'Explain one fundamental concept used in ' + targetRole + ' as if teaching a beginner.', category: 'Role Readiness', idealRubric: 'Expect a correct explanation, simple example, and awareness of limits.' },
        { questionText: 'When you encounter an unfamiliar tool or task in ' + targetRole + ', how do you learn it and verify your understanding?', category: 'Learning Agility', idealRubric: 'Expect documentation, small experiments, feedback, and evidence of learning.' },
        { questionText: 'Describe a simple problem you faced while working toward ' + targetRole + ' and the steps you took to solve it.', category: 'Problem Solving', idealRubric: 'Expect a structured process and concrete result.' },
        { questionText: 'How do you respond when a teammate reviews your work on a project related to ' + targetRole + ' and asks for changes?', category: 'Communication', idealRubric: 'Expect listening, clarifying, prioritizing feedback, and follow-through.' }
      ],
      intermediate: [
        { questionText: 'Walk through how you would plan and deliver a moderately complex assignment in ' + targetRole + '.', category: 'Role Readiness', idealRubric: 'Expect requirements, milestones, risks, testing, and communication.' },
        { questionText: 'A deliverable related to ' + targetRole + ' is failing unexpectedly. How would you isolate the cause and restore a reliable result?', category: 'Problem Solving', idealRubric: 'Expect reproduction, evidence, hypothesis testing, mitigation, and follow-up.' },
        { questionText: 'Describe a trade-off you made while working toward ' + targetRole + '. What alternatives did you consider?', category: 'Decision Making', idealRubric: 'Expect options, constraints, measurable trade-offs, and reasoned decision.' },
        { questionText: 'How do you verify the quality and completeness of work in ' + targetRole + ' before handoff?', category: 'Quality & Reliability', idealRubric: 'Expect acceptance criteria, checks, documentation, and clear handoff.' },
        { questionText: 'Describe a disagreement with a teammate about an approach relevant to ' + targetRole + '. How did you resolve it?', category: 'Communication', idealRubric: 'Expect respectful discussion, evidence, alignment, and outcome.' }
      ],
      advanced: [
        { questionText: 'Design an approach for a complex, high-impact problem in ' + targetRole + '. Explain the architecture or operating model and trade-offs.', category: 'Systems Thinking', idealRubric: 'Expect constraints, alternatives, failure modes, scalability, and measurable outcomes.' },
        { questionText: 'A critical ' + targetRole + ' workflow has repeated incidents. How would you lead diagnosis, mitigation, and prevention?', category: 'Reliability Engineering', idealRubric: 'Expect incident response, root-cause analysis, observability, corrective actions, and ownership.' },
        { questionText: 'What security, privacy, or compliance risks would you examine in a high-impact ' + targetRole + ' project?', category: 'Risk & Security', idealRubric: 'Expect threat identification, data minimization, controls, verification, and residual risk.' },
        { questionText: 'How would you scale a ' + targetRole + ' process or system while maintaining quality under growing demand?', category: 'Scalability', idealRubric: 'Expect bottleneck measurement, capacity planning, automation, and quality safeguards.' },
        { questionText: 'How do you decide whether to pay down technical or process debt versus delivering a new requirement in ' + targetRole + '?', category: 'Prioritization', idealRubric: 'Expect impact/risk, opportunity cost, staged remediation, and transparent decisions.' }
      ],
      expert: [
        { questionText: 'Set a multi-year technical or operational strategy for a ' + targetRole + ' function. How would you translate it into measurable execution?', category: 'Strategic Leadership', idealRubric: 'Expect strategy, outcomes, capability roadmap, governance, and feedback loops.' },
        { questionText: 'How would you align multiple teams around a major ' + targetRole + ' change when they have competing priorities?', category: 'Organizational Leadership', idealRubric: 'Expect stakeholder mapping, decision rights, sequencing, communication, and accountability.' },
        { questionText: 'Describe how you would allocate limited investment across reliability, innovation, talent development, and operational risk in ' + targetRole + '.', category: 'Investment Prioritization', idealRubric: 'Expect evidence-based portfolio decisions, risk weighting, and measurable outcomes.' },
        { questionText: 'A major ' + targetRole + ' decision has long-term consequences but incomplete information. How do you decide and preserve optionality?', category: 'Executive Judgment', idealRubric: 'Expect assumptions, reversible decisions, scenarios, guardrails, and review points.' },
        { questionText: 'How do you develop senior capability and succession in a ' + targetRole + ' team without creating single points of failure?', category: 'People Leadership', idealRubric: 'Expect coaching, documentation, delegation, cross-training, and measurable growth.' }
      ]
    };

    const isFullStack = /full[\s-]?stack/i.test(targetRole);
    const bank = (isFullStack ? fullStackBanks : genericBanks)[level];
    return bank.map((seed, index) => ({
      questionNumber: index + 1,
      questionText: seed.questionText,
      category: seed.category,
      difficulty: level,
      idealRubric: seed.idealRubric
    }));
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
