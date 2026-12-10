import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import AnalyticsPage from './AnalyticsPage';
import * as apiClient from '../../api/client';
import * as AuthContextModule from '../../context/AuthContext';

vi.mock('../../context/AuthContext', () => ({ useAuth: vi.fn() }));

describe('Career analytics availability states', () => {
  afterEach(() => vi.restoreAllMocks());

  beforeEach(() => {
    vi.mocked(AuthContextModule.useAuth).mockReturnValue({ user: { id: 'analytics-test-user' }, profile: null } as any);
  });

  it('reloads and clears prior analytics when the authenticated account changes', async () => {
    let userId = 'analytics-user-a';
    vi.mocked(AuthContextModule.useAuth).mockImplementation(() => ({ user: { id: userId }, profile: null } as any));
    vi.spyOn(apiClient, 'api').mockImplementation(async () => ({
      analytics: {
        hasSufficientData: true,
        activityEventCount: 1,
        recentActivity: [],
        tasks: { hasData: false, total: 0, completed: 0, percent: 0 },
        resume: { hasData: true, overallScore: userId === 'analytics-user-a' ? 80 : 25, totalUploaded: 1, impactScore: 50, brevityScore: 60 },
        interviews: { hasData: false },
        skills: { hasData: false },
        projects: { hasData: false },
        learning: { hasData: false }
      }
    } as any));

    const view = render(<AnalyticsPage />);
    expect(await screen.findByText('80%')).toBeTruthy();
    userId = 'analytics-user-b';
    view.rerender(<AnalyticsPage />);
    await waitFor(() => expect(screen.getByText('25%')).toBeTruthy());
    expect(screen.queryByText('80%')).toBeNull();
  });

  it('labels the deterministic resume heuristic without claiming an ATS score', async () => {
    vi.spyOn(apiClient, 'api').mockResolvedValueOnce({
      analytics: {
        hasSufficientData: true,
        activityEventCount: 0,
        recentActivity: [],
        resume: { hasData: true, overallScore: 63, totalUploaded: 1, impactScore: 45, brevityScore: 80 },
        tasks: { hasData: false, total: 0, completed: 0, percent: 0 },
        interviews: { hasData: false },
        skills: { hasData: false },
        projects: { hasData: false },
        learning: { hasData: false }
      }
    });
    render(<AnalyticsPage />);
    expect(await screen.findByText('63%')).toBeTruthy();
    expect(screen.getByText(/Deterministic resume indicator/)).toBeTruthy();
    expect(screen.queryByText(/ATS Score/)).toBeNull();
    expect(screen.queryByText(/ATS metrics/)).toBeNull();
  });

  it('renders project portfolio totals from saved analytics data', async () => {
    vi.spyOn(apiClient, 'api').mockResolvedValueOnce({
      analytics: {
        hasSufficientData: true,
        activityEventCount: 0,
        recentActivity: [],
        resume: { hasData: false },
        tasks: { hasData: false, total: 0, completed: 0, percent: 0 },
        interviews: { hasData: false },
        skills: { hasData: false },
        learning: { hasData: false },
        projects: { hasData: true, total: 4, completed: 2 }
      }
    });
    render(<AnalyticsPage />);
    expect(await screen.findByText('Project Portfolio')).toBeTruthy();
    expect(screen.getByText('4')).toBeTruthy();
    expect(screen.getByText('Saved projects · 2 completed')).toBeTruthy();
  });

  it('shows an unavailable state instead of presenting a failed request as empty analytics', async () => {
    vi.spyOn(apiClient, 'api').mockRejectedValueOnce(new Error('Network unavailable'));

    render(<AnalyticsPage />);

    expect(await screen.findByRole('alert')).toBeTruthy();
    expect(screen.getByText('Analytics unavailable')).toBeTruthy();
    expect(screen.getByText('Network unavailable')).toBeTruthy();
    expect(screen.queryByText('No data yet')).toBeNull();
  });

  it('retries a failed request and renders saved analytics after recovery', async () => {
    const api = vi.spyOn(apiClient, 'api')
      .mockRejectedValueOnce(new Error('Temporary failure'))
      .mockResolvedValueOnce({
        analytics: {
          hasSufficientData: true,
          activityEventCount: 2,
          recentActivity: [],
          tasks: { hasData: false, total: 0, completed: 0, percent: 0 },
          resume: { hasData: false },
          interviews: { hasData: false },
          skills: { hasData: true, acquired: 2, gapsIdentified: 1 },
          projects: { hasData: false },
          learning: { hasData: false }
        }
      });

    render(<AnalyticsPage />);
    fireEvent.click(await screen.findByRole('button', { name: 'Retry analytics' }));

    await waitFor(() => expect(api).toHaveBeenCalledTimes(2));
    expect(await screen.findByText('Career Activity & Progress')).toBeTruthy();
    expect(screen.getByText('Career Records Available')).toBeTruthy();
  });
});
