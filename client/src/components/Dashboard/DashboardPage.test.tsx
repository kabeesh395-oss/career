import { afterEach, describe, expect, it, vi } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import DashboardPage from './DashboardPage';
import * as apiClient from '../../api/client';
import * as AuthContextModule from '../../context/AuthContext';

vi.mock('../Common/PatternWaves', () => ({ default: () => null }));

describe('Dashboard account-scoped analytics', () => {
  afterEach(() => vi.restoreAllMocks());

  it('keeps readiness uncalibrated when career activity exists but readiness confidence is zero', async () => {
    vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue({
      user: { id: 'activity-only-user', fullName: 'Activity User', email: 'activity@example.test', role: 'user' },
      profile: null
    } as any);
    vi.spyOn(apiClient, 'api').mockImplementation(async (path: string) => {
      if (path === '/analytics/dashboard') {
        return {
          analytics: {
            readinessScore: 0,
            hasSufficientData: true,
            targetRole: 'Backend developer',
            onboardingCompleted: true,
            tasks: { total: 0, completed: 0, percent: 0 },
            interviews: { completed: 0, averageScore: 0, hasData: false },
            skills: { acquired: 0, gapsIdentified: 0, hasData: false },
            projects: { total: 1, completed: 0, hasData: true },
            resume: null,
            recentActivity: []
          }
        } as any;
      }
      if (path === '/readiness/current') {
        return {
          snapshot: {
            overallScore: 0,
            overallConfidence: 0,
            scoreVersion: 'test',
            pillars: {}
          }
        } as any;
      }
      if (path === '/roadmap') return { roadmap: null, items: [] } as any;
      if (path === '/career/next-best-action') return { action: null } as any;
      throw new Error('Unexpected dashboard request: ' + path);
    });

    render(<DashboardPage onNavigate={vi.fn()} />);
    await waitFor(() => {
      expect(screen.getByTestId('readiness-index-value').textContent).toBe('Calibrating');
    });
  });

  it('reloads and clears the previous account metrics when the authenticated user changes', async () => {
    let accountId = 'user-a';
    vi.spyOn(AuthContextModule, 'useAuth').mockImplementation(() => ({
      user: { id: accountId, fullName: accountId, email: accountId + '@example.test', role: 'user' },
      profile: null
    } as any));
    vi.spyOn(apiClient, 'api').mockImplementation(async (path: string) => {
      if (path === '/analytics/dashboard') {
        return {
          analytics: {
            readinessScore: accountId === 'user-a' ? 80 : 25,
            targetRole: 'Test role',
            onboardingCompleted: true,
            tasks: { total: 0, completed: 0, percent: 0 },
            interviews: { completed: 0, averageScore: 0, hasData: false },
            skills: { acquired: 0, gapsIdentified: 0, hasData: false },
            projects: { total: 0, completed: 0, hasData: false },
            resume: null,
            recentActivity: []
          }
        } as any;
      }
      if (path === '/readiness/current') {
        return {
          snapshot: {
            overallScore: accountId === 'user-a' ? 80 : 25,
            overallConfidence: 0.5,
            scoreVersion: 'test',
            pillars: {}
          }
        } as any;
      }
      if (path === '/roadmap') return { roadmap: null, items: [] } as any;
      if (path === '/career/next-best-action') return { action: null } as any;
      throw new Error('Unexpected dashboard request: ' + path);
    });

    const view = render(<DashboardPage onNavigate={vi.fn()} />);
    await waitFor(() => expect(screen.getByTestId('readiness-index-value').textContent).toBe('80%'));

    accountId = 'user-b';
    view.rerender(<DashboardPage onNavigate={vi.fn()} />);
    await waitFor(() => expect(screen.getByTestId('readiness-index-value').textContent).toBe('25%'));
  });
});
