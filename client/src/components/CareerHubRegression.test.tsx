import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor, fireEvent } from '@testing-library/react';
import { navItems } from './Layout/Sidebar';
import { PRIMARY_NAV_ITEMS } from './Layout/BottomNav';
import { normalizeSkillGap } from './Career/CareerPage';
import DashboardPage from './Dashboard/DashboardPage';
import AnalyticsPage from './Analytics/AnalyticsPage';
import AppHeader from './Layout/AppHeader';
import AssessmentPage from './Assessments/AssessmentPage';
import { resolveRoute } from '../navigation';
import * as apiModule from '../api/client';
import * as AuthContextModule from '../context/AuthContext';

vi.mock('./Common/PatternWaves', () => ({
  default: () => <div data-testid="pattern-waves-mock" />,
}));

describe('Career Hub 5-Section & Data Integrity Regressions', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('keeps strictly the 5 primary navigation sections in Sidebar and BottomNav', () => {
    expect(navItems.map(i => i.id)).toEqual(['home', 'resume', 'practice', 'skills', 'profile']);
    expect(PRIMARY_NAV_ITEMS.map(i => i.id)).toEqual(['home', 'resume', 'practice', 'skills', 'profile']);
  });

  it('routes Practice to the evidence assessment tab', () => {
    expect(resolveRoute('#/practice/assessment')).toEqual({ section: 'practice', subTab: 'assessment' });
  });

  it('loads aptitude questions and persists a scored attempt through the assessment UI', async () => {
    const questionData = {
      questions: [
        { id: 'q1', prompt: 'Question one?', options: ['A', 'B'] },
        { id: 'q2', prompt: 'Question two?', options: ['A', 'B'] },
        { id: 'q3', prompt: 'Question three?', options: ['A', 'B'] },
        { id: 'q4', prompt: 'Question four?', options: ['A', 'B'] },
        { id: 'q5', prompt: 'Question five?', options: ['A', 'B'] },
      ],
    };
    const history = { attempts: [] as any[] };
    const apiSpy = vi.spyOn(apiModule, 'api').mockImplementation(async (endpoint: string, options?: any) => {
      if (endpoint === '/assessments/aptitude/questions') return questionData;
      if (endpoint === '/assessments/history') return history;
      if (endpoint === '/assessments/aptitude' && options?.method === 'POST') {
        return { id: 'attempt-1', score: 80, evidence: { correct: 4, total: 5 }, readiness: {} };
      }
      return {};
    });

    vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue({ user: { id: 'assessment-regression-user' }, profile: null } as any);
    render(<AssessmentPage />);
    expect(await screen.findByText(/Question one\?/)).toBeDefined();
    screen.getAllByLabelText('A').forEach(option => fireEvent.click(option));
    fireEvent.click(screen.getByRole('button', { name: 'Submit aptitude assessment' }));
    expect(await screen.findByText('Latest result: Aptitude')).toBeDefined();
    expect(screen.getByText('80%')).toBeDefined();
    expect(apiSpy).toHaveBeenCalledWith('/assessments/aptitude', expect.objectContaining({ method: 'POST' }));
  });

  it('normalizes both camelCase and snake_case skill gaps cleanly', () => {
    const camel = normalizeSkillGap({
      skillName: 'PostgreSQL',
      category: 'Databases',
      currentLevel: 2,
      requiredLevel: 4,
      priority: 'high',
      recommendation: 'Practice indexing',
    });
    const snake = normalizeSkillGap({
      skill_name: 'Docker',
      category: 'DevOps',
      current_level: 1,
      required_level: 3,
      priority: 'medium',
      recommendation: 'Build container images',
    });

    expect(camel).toEqual({
      skillName: 'PostgreSQL',
      category: 'Databases',
      currentLevel: 2,
      requiredLevel: 4,
      priority: 'high',
      recommendation: 'Practice indexing',
    });

    expect(snake).toEqual({
      skillName: 'Docker',
      category: 'DevOps',
      currentLevel: 1,
      requiredLevel: 3,
      priority: 'medium',
      recommendation: 'Build container images',
    });
  });

  it('shows honest empty/uncalibrated states on Home instead of "undefined%" or fabricated defaults', async () => {
    vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue({
      user: { id: 'u1', email: 'alex@example.com', fullName: 'Alex', role: 'user' },
      profile: {
        id: 'p1',
        user_id: 'u1',
        headline: '',
        bio: '',
        location: '',
        education: '',
        experience_years: 0,
        target_role: '',
        target_industry: '',
        target_salary: '',
        current_readiness_score: 0,
        onboarding_completed: 0,
      },
      loading: false,
      login: vi.fn(),
      signup: vi.fn(),
      logout: vi.fn(),
      refreshProfile: vi.fn().mockResolvedValue(true),
    });

    vi.spyOn(apiModule, 'api').mockImplementation(async (endpoint: string) => {
      if (endpoint === '/analytics/dashboard') {
        return {
          analytics: {
            hasSufficientData: false,
            readinessScore: null,
            readinessConfidence: null,
            activityEventCount: 0,
            targetRole: null,
            onboardingCompleted: false,
            tasks: { total: 0, completed: 0, percent: 0, hasData: false },
            interviews: { completed: 0, averageScore: 0, hasData: false },
            skills: { acquired: 0, gapsIdentified: 0, hasData: false },
            projects: { total: 0, completed: 0, hasData: false },
            resume: { totalUploaded: 0, hasData: false },
            recentActivity: [],
          },
        };
      }
      if (endpoint === '/career/next-best-action') {
        return { action: null };
      }
      if (endpoint === '/readiness/current') {
        const pillarNames = [
          'technical_skills', 'resume_ats', 'projects_github', 'aptitude', 'communication',
          'interview', 'profile', 'job_alignment', 'learning_consistency'
        ];
        return {
          snapshot: {
            overallScore: 0,
            overallConfidence: 0,
            pillars: Object.fromEntries(pillarNames.map(name => [name, {
              score: 0, confidence: 0, evidence: [], gaps: ['No evidence has been recorded yet.'], nextActions: []
            }]))
          }
        };
      }
      if (endpoint === '/roadmap') {
        return { roadmap: null, items: [] };
      }
      return {};
    });

    const navigate = vi.fn();
    render(<DashboardPage onNavigate={navigate} />);

    await waitFor(() => {
      expect(screen.getByText('Calibrating')).toBeDefined();
      expect(screen.getByText('0/9')).toBeDefined();
      expect(screen.getByTestId('readiness-index-value').textContent).toBe('Calibrating');
      expect(screen.getByRole('button', { name: 'Complete profile setup' })).toBeDefined();
    });
    fireEvent.click(screen.getByRole('button', { name: 'Complete profile setup' }));
    expect(navigate).toHaveBeenCalledWith('profile');

    expect(screen.getAllByText('Not set').length).toBeGreaterThan(0);
    expect(screen.getByText('No resume analyzed')).toBeDefined();
    expect(screen.queryByText(/undefined%/i)).toBeNull();
  });

  it('marks partial dashboard failures as unavailable instead of showing fabricated zero metrics', async () => {
    vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue({
      user: { id: 'u1', email: 'candidate@example.test', fullName: 'Candidate', role: 'user' },
      profile: null, loading: false, login: vi.fn(), signup: vi.fn(), logout: vi.fn(),
      refreshProfile: vi.fn().mockResolvedValue(true),
    });
    vi.spyOn(apiModule, 'api').mockImplementation(async (endpoint: string) => {
      if (endpoint === '/analytics/dashboard') throw new Error('Analytics service unavailable');
      if (endpoint === '/career/next-best-action') return { action: null };
      if (endpoint === '/roadmap') return { roadmap: null, items: [] };
      if (endpoint === '/readiness/current') return { snapshot: null, nextAction: null };
      return {};
    });

    render(<DashboardPage onNavigate={vi.fn()} />);

    expect(await screen.findByRole('status')).toBeDefined();
    expect(screen.getAllByText('Analytics unavailable').length).toBeGreaterThan(0);
    expect(screen.getByText('Calibrating')).toBeDefined();
    expect(screen.getByText('Recent Career Activity')).toBeDefined();
    expect(screen.getByText('Activity data unavailable.')).toBeDefined();
  });
  it('shows a recoverable unavailable state when every dashboard API request fails', async () => {
    vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue({
      user: { id: 'u1', email: 'alex@example.com', fullName: 'Alex', role: 'user' },
      profile: null,
      loading: false,
      login: vi.fn(),
      signup: vi.fn(),
      logout: vi.fn(),
      refreshProfile: vi.fn().mockResolvedValue(true),
    });
    vi.spyOn(apiModule, 'api').mockRejectedValue(new Error('Network unavailable'));

    render(<DashboardPage onNavigate={vi.fn()} />);

    expect(await screen.findByRole('alert')).toBeDefined();
    expect(screen.getByText('Dashboard unavailable')).toBeDefined();
    expect(screen.getByRole('button', { name: 'Reload dashboard' })).toBeDefined();
    expect(screen.queryByText('Readiness Index')).toBeNull();
  });

  it('allows analytics retry after an API error and avoids security-audit wording for activity events', async () => {
    const apiSpy = vi.spyOn(apiModule, 'api')
      .mockRejectedValueOnce(new Error('Network unavailable'))
      .mockResolvedValueOnce({
        analytics: {
          hasSufficientData: false,
          activityEventCount: 0,
          recentActivity: [],
          resume: { hasData: false },
          skills: { hasData: false },
          tasks: { hasData: false },
          interviews: { hasData: false },
          learning: { hasData: false },
        },
      });

    render(<AnalyticsPage />);
    fireEvent.click(await screen.findByRole('button', { name: 'Retry analytics' }));

    await waitFor(() => expect(apiSpy).toHaveBeenCalledTimes(2));
    expect(await screen.findByText('Recent events')).toBeDefined();
    expect(screen.queryByText('Audit Events')).toBeNull();
    expect(screen.queryByRole('alert')).toBeNull();
  });

  it('shows error indicator rather than fake success when AppHeader refresh fails', async () => {
    const refreshMock = vi.fn().mockResolvedValue(false);
    vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue({
      user: { id: 'u1', email: 'alex@example.com', fullName: 'Alex', role: 'user' },
      profile: null,
      loading: false,
      login: vi.fn(),
      signup: vi.fn(),
      logout: vi.fn(),
      refreshProfile: refreshMock,
    });

    render(<AppHeader onNavigate={vi.fn()} activePage="home" />);

    const syncBtn = screen.getByTestId('sync-button');
    fireEvent.click(syncBtn);

    await waitFor(() => {
      expect(refreshMock).toHaveBeenCalledTimes(1);
      expect(syncBtn.getAttribute('title')).toBe('Failed to refresh data from server');
    });
  });
});
