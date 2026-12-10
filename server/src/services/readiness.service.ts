import crypto from 'crypto';
import { getDatabase } from '../db/database.js';
import { NextBestAction, NextBestActionService } from './nextBestAction.service.js';

export const READINESS_SCORE_VERSION = 'v1.0.0';

export type ReadinessPillar =
  | 'technical_skills'
  | 'resume_ats'
  | 'projects_github'
  | 'aptitude'
  | 'communication'
  | 'interview'
  | 'profile'
  | 'job_alignment'
  | 'learning_consistency';

export interface PillarResult {
  score: number;
  confidence: number;
  evidence: string[];
  gaps: string[];
  nextActions: string[];
}

export interface ReadinessSnapshot {
  id: string;
  userId: string;
  overallScore: number;
  overallConfidence: number;
  scoreVersion: string;
  pillars: Record<ReadinessPillar, PillarResult>;
  evidenceCoverage: Record<ReadinessPillar, { hasEvidence: boolean; count: number }>;
  sourceEventId: string | null;
  calculatedAt: string;
}

export interface ReadinessAction {
  id: string;
  pillar: ReadinessPillar;
  title: string;
  reason: string;
  estimatedMinutes: number;
  impactScore: number;
  difficulty: 'easy' | 'medium' | 'hard';
  prerequisites: string[];
  deepLink: string;
  evidenceRequired: string;
  status: 'recommended';
  completedAt: null;
  category: NextBestAction['category'];
  ctaText: string;
}

const PILLAR_WEIGHTS: Record<ReadinessPillar, number> = {
  technical_skills: 20,
  resume_ats: 15,
  projects_github: 15,
  aptitude: 10,
  communication: 10,
  interview: 10,
  profile: 5,
  job_alignment: 5,
  learning_consistency: 10
};

const emptyPillar = (nextAction: string): PillarResult => ({
  score: 0,
  confidence: 0,
  evidence: [],
  gaps: ['No evidence has been recorded yet.'],
  nextActions: [nextAction]
});

function clamp(value: number, min = 0, max = 100): number {
  return Math.max(min, Math.min(max, Math.round(value)));
}

function asNumber(value: unknown, fallback = 0): number {
  const result = Number(value);
  return Number.isFinite(result) ? result : fallback;
}

function toAction(action: NextBestAction): ReadinessAction {
  const pillarByCategory: Record<NextBestAction['category'], ReadinessPillar> = {
    onboarding: 'profile',
    skill_gap: 'technical_skills',
    roadmap_task: 'learning_consistency',
    resume: 'resume_ats',
    interview: 'interview',
    portfolio: 'projects_github',
    career_advance: 'job_alignment'
  };
  const impactByPriority = { urgent: 95, high: 75, medium: 55 } as const;
  const difficulty = action.estimatedMinutes <= 5 ? 'easy' : action.estimatedMinutes <= 20 ? 'medium' : 'hard';
  return {
    id: action.actionId,
    pillar: pillarByCategory[action.category],
    title: action.title,
    reason: action.whyItMatters,
    estimatedMinutes: action.estimatedMinutes,
    impactScore: impactByPriority[action.priority],
    difficulty,
    prerequisites: [],
    deepLink: action.targetRoute,
    evidenceRequired: action.evidence,
    status: 'recommended',
    completedAt: null,
    category: action.category,
    ctaText: action.ctaText
  };
}

function parseSnapshot(row: any): ReadinessSnapshot {
  return {
    id: row.id,
    userId: row.user_id,
    overallScore: row.overall_score,
    overallConfidence: row.overall_confidence,
    scoreVersion: row.score_version,
    pillars: JSON.parse(row.pillar_scores_json),
    evidenceCoverage: JSON.parse(row.evidence_coverage_json),
    sourceEventId: row.source_event_id || null,
    calculatedAt: row.created_at
  };
}

export class ReadinessService {
  public static calculateAndPersist(userId: string, sourceEventId?: string): ReadinessSnapshot {
    const db = getDatabase();
    const profile = db.prepare('SELECT * FROM profiles WHERE user_id = ?').get(userId) as any;
    const targetRole = profile?.target_role || null;

    const skills = db.prepare('SELECT id FROM user_skills WHERE user_id = ?').all(userId) as Array<{ id: string }>;
    const gaps = targetRole
      ? db.prepare('SELECT id, skill_name, gap_score FROM skill_gaps WHERE user_id = ? AND target_role = ? ORDER BY gap_score DESC').all(userId, targetRole) as Array<{ id: string; skill_name: string; gap_score: number }>
      : [];
    const latestResume = db.prepare('SELECT id, overall_score FROM resume_analysis WHERE user_id = ? ORDER BY created_at DESC LIMIT 1').get(userId) as any;
    const projects = db.prepare('SELECT id, status, repository_url, live_url FROM projects WHERE user_id = ?').all(userId) as Array<{ id: string; status: string; repository_url?: string | null; live_url?: string | null }>;
    const careerAnalysisRows = db.prepare(`SELECT event_data_json, timestamp FROM analytics_events WHERE user_id = ? AND event_name = 'career_analysis_generated' ORDER BY timestamp DESC LIMIT 20`).all(userId) as Array<{ event_data_json: string; timestamp: string }>;
    const currentRoleAnalysis = targetRole ? careerAnalysisRows.find(row => {
      try { return JSON.parse(row.event_data_json || '{}').targetRole === targetRole; }
      catch { return false; }
    }) : undefined;
    let currentRoleAnalysisData: Record<string, unknown> | null = null;
    if (currentRoleAnalysis) {
      try { currentRoleAnalysisData = JSON.parse(currentRoleAnalysis.event_data_json || '{}') as Record<string, unknown>; }
      catch { currentRoleAnalysisData = null; }
    }
    const learning = db.prepare('SELECT id, status FROM learning_progress WHERE user_id = ?').all(userId) as Array<{ id: string; status: string }>;

    const pillars: Record<ReadinessPillar, PillarResult> = {
      technical_skills: (skills.length > 0 || gaps.length > 0)
        ? {
            score: currentRoleAnalysisData
              ? clamp(asNumber(currentRoleAnalysisData.readinessScore))
              : 0,
            confidence: currentRoleAnalysisData
              ? Math.min(1, Math.max(0.2, (skills.length + gaps.length) / 5))
              : 0,
            evidence: [
              ...skills.map(skill => `user_skill:${skill.id}`),
              ...gaps.map(gap => `skill_gap:${gap.id}`),
              ...(currentRoleAnalysis ? [`career_analysis:${currentRoleAnalysis.timestamp}`] : [])
            ],
            gaps: gaps.length > 0
              ? gaps.slice(0, 3).map(gap => gap.skill_name)
              : currentRoleAnalysisData
                ? []
                : ['Run a target-role skill-gap calibration.'],
            nextActions: gaps.length > 0
              ? gaps.slice(0, 2).map(gap => `Improve ${gap.skill_name}`)
              : currentRoleAnalysisData
                ? ['Keep skill evidence current and repeat calibration after meaningful changes.']
                : ['Run career analysis against the target role.']
          }
        : emptyPillar('Add skills and run a target-role skill-gap calibration.'),
      resume_ats: latestResume
        ? { score: clamp(latestResume.overall_score), confidence: 0.5, evidence: [`resume_analysis:${latestResume.id}`], gaps: latestResume.overall_score < 80 ? ['Resume quality indicator is below the internal 80-point review threshold.'] : [], nextActions: latestResume.overall_score < 80 ? ['Review the deterministic resume-quality suggestions.'] : ['Compare the resume against a real target job description.'] }
        : emptyPillar('Upload a resume for a deterministic text-quality review.'),
      projects_github: projects.length > 0
        ? (() => {
            const linkedProjects = projects.filter(project =>
              [project.repository_url, project.live_url].some(url => typeof url === 'string' && url.trim().startsWith('https://'))
            );
            if (linkedProjects.length === 0) {
              return {
                score: 0,
                confidence: 0,
                evidence: projects.map(project => `project_record:${project.id}`),
                gaps: ['Add a public HTTPS repository or deployment URL.'],
                nextActions: ['Add a repository or deployment link, then verify ownership and project contents.']
              };
            }
            const completed = linkedProjects.filter(project => project.status === 'completed').length;
            return {
              score: clamp((completed / linkedProjects.length) * 100),
              confidence: Math.min(0.4, linkedProjects.length / 3 * 0.4),
              evidence: linkedProjects.map(project => `project_link:${project.id}`),
              gaps: [
                ...(completed === 0 ? ['No linked project is marked complete.'] : []),
                'Repository and deployment links are user-provided; ownership and contents are not verified.'
              ],
              nextActions: ['Connect GitHub and verify repository ownership and project contents.']
            };
          })()
        : emptyPillar('Add a project with repository or deployment evidence.'),
      aptitude: this.evidencePillar(db, userId, 'aptitude', 'Complete a quantitative and logical aptitude assessment.'),
      communication: this.evidencePillar(db, userId, 'communication', 'Complete a structured communication practice exercise.'),
      // Current mock-interview values are deterministic keyword/length practice indicators, not validated interview evidence.
      interview: emptyPillar('Complete interview practice and obtain qualified human review; the application practice indicator is not evidence of interview readiness.'),
      profile: profile
        ? (() => {
            const evidence: string[] = [];
            if (typeof profile.target_role === 'string' && profile.target_role.trim()) evidence.push(`profile:${profile.id}:target_role`);
            if (profile.onboarding_completed) evidence.push(`profile:${profile.id}:onboarding`);
            if (typeof profile.education === 'string' && profile.education.trim()) evidence.push(`profile:${profile.id}:education`);
            if (Number(profile.experience_years) > 0) evidence.push(`profile:${profile.id}:experience`);
            if (typeof profile.headline === 'string' && profile.headline.trim()) evidence.push(`profile:${profile.id}:headline`);
            return {
              score: clamp((profile.target_role ? 40 : 0) + (profile.onboarding_completed ? 30 : 0) + (profile.education ? 10 : 0) + (profile.experience_years ? 10 : 0) + (profile.headline ? 10 : 0)),
              confidence: Math.min(0.8, (evidence.length / 5) * 0.8),
              evidence,
              gaps: profile.onboarding_completed ? [] : ['Onboarding profile is incomplete.'],
              nextActions: profile.onboarding_completed ? ['Keep your target role and experience current.'] : ['Complete the career profile.']
            };
          })()
        : emptyPillar('Complete your career profile.'),
      job_alignment: this.evidencePillar(db, userId, 'job_alignment', 'Analyze a target job description.'),
      learning_consistency: learning.length > 0
        ? { score: clamp((learning.filter(item => item.status === 'completed').length / learning.length) * 100), confidence: Math.min(1, learning.length / 5), evidence: learning.map(item => `learning:${item.id}`), gaps: [], nextActions: ['Complete the next learning roadmap milestone.'] }
        : emptyPillar('Start a learning roadmap milestone.')
    };

    // Confidence scales each pillar's contribution; a weakly supported score
    // must not carry the same weight as a fully evidenced assessment.
    const weightedObserved = Object.entries(PILLAR_WEIGHTS).reduce((sum, [pillar, weight]) => {
      const result = pillars[pillar as ReadinessPillar];
      return sum + weight * result.confidence;
    }, 0);
    const weightedScore = Object.entries(PILLAR_WEIGHTS).reduce((sum, [pillar, weight]) => {
      const result = pillars[pillar as ReadinessPillar];
      return sum + result.score * weight * result.confidence;
    }, 0);
    const weightedConfidence = Object.entries(PILLAR_WEIGHTS).reduce((sum, [pillar, weight]) => {
      return sum + pillars[pillar as ReadinessPillar].confidence * weight;
    }, 0);

    const snapshotId = `rds_${Date.now()}_${crypto.randomBytes(4).toString('hex')}`;
    db.prepare(`
      INSERT INTO readiness_snapshots (
        id, user_id, overall_score, overall_confidence, score_version,
        pillar_scores_json, confidence_json, evidence_coverage_json, source_event_id
      ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
    `).run(
      snapshotId,
      userId,
      weightedObserved > 0 ? clamp(weightedScore / weightedObserved) : 0,
      Math.round((weightedConfidence / 100) * 100) / 100,
      READINESS_SCORE_VERSION,
      JSON.stringify(pillars),
      JSON.stringify(Object.fromEntries(Object.entries(pillars).map(([key, value]) => [key, value.confidence]))),
      JSON.stringify(Object.fromEntries(Object.entries(pillars).map(([key, value]) => [key, { hasEvidence: value.evidence.length > 0, count: value.evidence.length }]))),
      sourceEventId || null
    );

    return parseSnapshot(db.prepare('SELECT * FROM readiness_snapshots WHERE id = ?').get(snapshotId));
  }

  private static evidencePillar(db: ReturnType<typeof getDatabase>, userId: string, type: 'aptitude' | 'communication' | 'job_alignment', action: string): PillarResult {
    const rows = db.prepare(
      'SELECT id, score, evidence_json FROM career_evidence WHERE user_id = ? AND evidence_type = ? ORDER BY created_at DESC LIMIT 5'
    ).all(userId, type) as Array<{ id: string; score: number; evidence_json: string }>;
    if (rows.length === 0) return emptyPillar(action);
    const scores = rows.map(row => clamp(asNumber(row.score)));
    const latestScore = scores[0];
    return {
      score: latestScore,
      confidence: Math.min(1, rows.length / 3),
      evidence: rows.map(row => `career_evidence:${row.id}`),
      gaps: latestScore < 70 ? ['Latest evidence score is below the 70-point target.'] : [],
      nextActions: latestScore < 70 ? [action] : ['Repeat this exercise periodically to maintain current evidence.']
    };
  }

  public static getCurrent(userId: string, forceRecalculate = false): ReadinessSnapshot {
    const db = getDatabase();
    const latest = db.prepare('SELECT * FROM readiness_snapshots WHERE user_id = ? ORDER BY created_at DESC LIMIT 1').get(userId) as any;
    if (!forceRecalculate && latest) {
      const createdAt = Date.parse(String(latest.created_at).replace(' ', 'T') + 'Z');
      if (Number.isFinite(createdAt) && Date.now() - createdAt < 30_000) return parseSnapshot(latest);
    }
    return this.calculateAndPersist(userId, `readiness_recalculated_${Date.now()}`);
  }

  public static getHistory(userId: string, limit = 20): ReadinessSnapshot[] {
    const db = getDatabase();
    return (db.prepare('SELECT * FROM readiness_snapshots WHERE user_id = ? ORDER BY created_at DESC LIMIT ?').all(userId, Math.min(Math.max(limit, 1), 100)) as any[]).map(parseSnapshot);
  }

  public static getEvidence(userId: string): Record<ReadinessPillar, { hasEvidence: boolean; count: number }> {
    return this.getCurrent(userId).evidenceCoverage;
  }

  public static getNextAction(userId: string): ReadinessAction {
    return toAction(NextBestActionService.calculateNextBestAction(userId));
  }
}
