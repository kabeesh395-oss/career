import { afterEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import AnalyticsPage from './AnalyticsPage';
import * as apiClient from '../../api/client';

describe('Career analytics availability states', () => {
  afterEach(() => vi.restoreAllMocks());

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
