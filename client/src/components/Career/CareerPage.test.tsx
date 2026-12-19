import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import CareerPage from './CareerPage';
import * as apiClient from '../../api/client';
import * as AuthContextModule from '../../context/AuthContext';

vi.mock('../../context/AuthContext', () => ({ useAuth: vi.fn() }));

describe('Career gap analysis account and role provenance', () => {
  afterEach(() => vi.restoreAllMocks());

  beforeEach(() => {
    vi.mocked(AuthContextModule.useAuth).mockReturnValue({
      user: { id: 'career-user-a' },
      profile: { target_role: 'AI / Machine Learning Engineer', current_readiness_score: 0 },
      refreshProfile: vi.fn()
    } as any);
  });

  it('clears prior account gaps and loads the new account gaps', async () => {
    let userId = 'career-user-a';
    vi.mocked(AuthContextModule.useAuth).mockImplementation(() => ({
      user: { id: userId },
      profile: { target_role: 'AI / Machine Learning Engineer', current_readiness_score: 0 },
      refreshProfile: vi.fn()
    } as any));
    const api = vi.spyOn(apiClient, 'api').mockImplementation(async () => ({
      gaps: [{
        skill_name: userId === 'career-user-a' ? 'Account A gap' : 'Account B gap',
        category: 'Engineering', current_level: 1, required_level: 4, priority: 'high'
      }]
    }));

    const view = render(<CareerPage />);
    expect(await screen.findByText('Account A gap')).toBeTruthy();
    userId = 'career-user-b';
    view.rerender(<CareerPage />);
    expect(await screen.findByText('Account B gap')).toBeTruthy();
    expect(screen.queryByText('Account A gap')).toBeNull();
    expect(api).toHaveBeenCalledTimes(2);
  });

  it('does not invent a default target role and navigates to profile setup', async () => {
    const onNavigate = vi.fn();
    vi.mocked(AuthContextModule.useAuth).mockReturnValue({
      user: { id: 'career-user-no-role' },
      profile: { target_role: '', current_readiness_score: 0 },
      refreshProfile: vi.fn()
    } as any);
    const api = vi.spyOn(apiClient, 'api').mockResolvedValue({ gaps: [] } as any);

    render(<CareerPage onNavigate={onNavigate} />);
    expect(await screen.findByText(/Target role not configured/)).toBeTruthy();
    const runButton = screen.getByRole('button', { name: 'Run Gap Analysis' });
    expect((runButton as HTMLButtonElement).disabled).toBe(true);
    fireEvent.click(screen.getByRole('button', { name: 'Set target role in Profile' }));
    expect(onNavigate).toHaveBeenCalledWith('profile/general');
    expect(api).toHaveBeenCalledTimes(1);
    expect(api).not.toHaveBeenCalledWith('/career/analyze', expect.anything());
  });

  it('ignores a career analysis response that resolves after the account changes', async () => {
    let userId = 'career-user-a';
    const refreshProfile = vi.fn();
    vi.mocked(AuthContextModule.useAuth).mockImplementation(() => ({
      user: { id: userId },
      profile: { target_role: 'AI / Machine Learning Engineer', current_readiness_score: 0 },
      refreshProfile
    } as any));
    let resolveAnalysis!: (value: any) => void;
    const analysis = new Promise(resolve => { resolveAnalysis = resolve; });
    vi.spyOn(apiClient, 'api').mockImplementation(async (endpoint: string, options?: any) => {
      if (endpoint === '/career/skill-gaps') return { gaps: [] };
      if (endpoint === '/career/analyze' && options?.method === 'POST') return analysis as any;
      return {};
    });

    const view = render(<CareerPage />);
    fireEvent.click(await screen.findByRole('button', { name: 'Run Gap Analysis' }));
    userId = 'career-user-b';
    view.rerender(<CareerPage />);
    resolveAnalysis({ readinessScore: 91, skillGaps: [{ skillName: 'Stale account gap' }] });
    await waitFor(() => expect(screen.queryByText('Stale account gap')).toBeNull());
    expect(refreshProfile).not.toHaveBeenCalled();
    expect(screen.queryByText('91%')).toBeNull();
  });
});
