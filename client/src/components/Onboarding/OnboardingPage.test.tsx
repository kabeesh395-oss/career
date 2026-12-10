import { afterEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import OnboardingPage from './OnboardingPage';
import * as apiClient from '../../api/client';
import * as AuthContextModule from '../../context/AuthContext';

describe('First-run onboarding journey', () => {
  afterEach(() => vi.restoreAllMocks());

  it('loads supported roles and canonical skills, then saves explicit onboarding choices', async () => {
    const refreshProfile = vi.fn().mockResolvedValue(true);
    const onComplete = vi.fn();
    const onSkip = vi.fn();
    vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue({
      user: { id: 'user-1', email: 'candidate@example.test', fullName: 'Candidate', role: 'user' },
      profile: { target_role: '', experience_years: 0, onboarding_completed: 0 },
      loading: false,
      login: vi.fn(),
      signup: vi.fn(),
      logout: vi.fn(),
      refreshProfile
    } as any);
    vi.spyOn(apiClient, 'api').mockImplementation(async (endpoint: string, options?: any) => {
      if (endpoint === '/career/supported-roles') return { roles: ['AI / Machine Learning Engineer', 'Backend Engineer'] };
      if (endpoint === '/career/skills-catalog') return {
        skills: [
          { id: 'skill-python', name: 'Python', category: 'Programming' },
          { id: 'skill-sql', name: 'SQL', category: 'Databases' }
        ]
      };
      if (endpoint === '/profile/onboarding' && options?.method === 'POST') {
        return { profile: { onboarding_completed: 1 } };
      }
      return {};
    });

    render(<OnboardingPage onComplete={onComplete} onSkip={onSkip} />);

    fireEvent.change(await screen.findByLabelText('Target role'), {
      target: { value: 'AI / Machine Learning Engineer' }
    });
    fireEvent.change(screen.getByLabelText('Professional experience (years)'), {
      target: { value: '0' }
    });
    fireEvent.click(screen.getByLabelText(/Python/));
    fireEvent.click(screen.getByRole('button', { name: 'Save and open Career Hub' }));

    await waitFor(() => expect(onComplete).toHaveBeenCalledTimes(1));
    expect(refreshProfile).toHaveBeenCalledTimes(1);
    expect(apiClient.api).toHaveBeenCalledWith('/profile/onboarding', expect.objectContaining({
      method: 'POST',
      body: JSON.stringify({
        targetRole: 'AI / Machine Learning Engineer',
        experienceYears: 0,
        selectedSkillIds: ['skill-python']
      })
    }));
    expect(onSkip).not.toHaveBeenCalled();
  });

  it('clears selected role, experience and skills when the authenticated account changes', async () => {
    let userId = 'onboarding-user-a';
    let profile: any = { target_role: '', experience_years: 3, onboarding_completed: 0 };
    vi.spyOn(AuthContextModule, 'useAuth').mockImplementation(() => ({
      user: { id: userId, email: 'candidate@example.test', fullName: 'Candidate', role: 'user' },
      profile,
      loading: false,
      login: vi.fn(), signup: vi.fn(), logout: vi.fn(), refreshProfile: vi.fn().mockResolvedValue(true)
    } as any));
    vi.spyOn(apiClient, 'api').mockImplementation(async (endpoint: string) => {
      if (endpoint === '/career/supported-roles') return { roles: ['AI / Machine Learning Engineer', 'Backend Engineer'] };
      if (endpoint === '/career/skills-catalog') return { skills: [{ id: 'skill-python', name: 'Python', category: 'Programming' }] };
      return {};
    });

    const view = render(<OnboardingPage onComplete={vi.fn()} onSkip={vi.fn()} />);
    fireEvent.change(await screen.findByLabelText('Target role'), { target: { value: 'AI / Machine Learning Engineer' } });
    fireEvent.click(screen.getByLabelText(/Python/));
    expect((screen.getByLabelText('Professional experience (years)') as HTMLInputElement).value).toBe('3');

    userId = 'onboarding-user-b';
    profile = null;
    view.rerender(<OnboardingPage onComplete={vi.fn()} onSkip={vi.fn()} />);

    await waitFor(() => {
      expect((screen.getByLabelText('Target role') as HTMLSelectElement).value).toBe('');
      expect((screen.getByLabelText('Professional experience (years)') as HTMLInputElement).value).toBe('0');
      expect((screen.getByLabelText(/Python/) as HTMLInputElement).checked).toBe(false);
    });
  });

  it('allows a user to defer setup without marking onboarding complete', async () => {
    vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue({
      user: { id: 'user-1', email: 'candidate@example.test', fullName: 'Candidate', role: 'user' },
      profile: { target_role: '', experience_years: 0, onboarding_completed: 0 },
      loading: false,
      login: vi.fn(),
      signup: vi.fn(),
      logout: vi.fn(),
      refreshProfile: vi.fn()
    } as any);
    vi.spyOn(apiClient, 'api').mockImplementation(async (endpoint: string) => {
      if (endpoint === '/career/supported-roles') return { roles: ['Backend Engineer'] };
      if (endpoint === '/career/skills-catalog') return { skills: [] };
      return {};
    });
    const onSkip = vi.fn();

    render(<OnboardingPage onComplete={vi.fn()} onSkip={onSkip} />);
    fireEvent.click(await screen.findByRole('button', { name: 'Do this later' }));

    expect(onSkip).toHaveBeenCalledTimes(1);
    expect(apiClient.api).not.toHaveBeenCalledWith('/profile/onboarding', expect.anything());
  });
});
