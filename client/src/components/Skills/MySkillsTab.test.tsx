import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import MySkillsTab from './MySkillsTab';
import * as apiClient from '../../api/client';
import * as AuthContextModule from '../../context/AuthContext';

vi.mock('../../context/AuthContext', () => ({ useAuth: vi.fn() }));

describe('My skills account isolation', () => {
  afterEach(() => vi.restoreAllMocks());

  beforeEach(() => {
    vi.mocked(AuthContextModule.useAuth).mockReturnValue({ user: { id: 'skills-user-a' }, refreshProfile: vi.fn() } as any);
  });

  it('clears the prior account skills and reloads the new account skills', async () => {
    let userId = 'skills-user-a';
    vi.mocked(AuthContextModule.useAuth).mockImplementation(() => ({ user: { id: userId }, refreshProfile: vi.fn() } as any));
    const api = vi.spyOn(apiClient, 'api').mockImplementation(async (endpoint: string) => {
      if (endpoint === '/profile') return { skills: [{
        id: `record-${userId}`, skill_id: `skill-${userId}`, proficiency_level: 2,
        name: userId === 'skills-user-a' ? 'Account A TypeScript' : 'Account B Kotlin', category: 'Languages'
      }] };
      if (endpoint === '/career/skills-catalog') return { skills: [] };
      return {};
    });

    const view = render(<MySkillsTab />);
    expect(await screen.findByText('Account A TypeScript')).toBeTruthy();
    userId = 'skills-user-b';
    view.rerender(<MySkillsTab />);
    expect(await screen.findByText('Account B Kotlin')).toBeTruthy();
    expect(screen.queryByText('Account A TypeScript')).toBeNull();
    expect(api).toHaveBeenCalledTimes(4);
  });

  it('ignores a skill mutation response that arrives after the account changes', async () => {
    let userId = 'skills-user-a';
    const refreshProfile = vi.fn();
    vi.mocked(AuthContextModule.useAuth).mockImplementation(() => ({ user: { id: userId }, refreshProfile } as any));
    let resolveMutation!: (value: any) => void;
    const mutation = new Promise(resolve => { resolveMutation = resolve; });
    const api = vi.spyOn(apiClient, 'api').mockImplementation(async (endpoint: string, options?: any) => {
      if (endpoint === '/profile') return { skills: [{
        id: `record-${userId}`, skill_id: `skill-${userId}`, proficiency_level: 2,
        name: userId === 'skills-user-a' ? 'Account A TypeScript' : 'Account B Kotlin', category: 'Languages'
      }] };
      if (endpoint === '/career/skills-catalog') return { skills: [] };
      if (endpoint === '/profile/skills' && options?.method === 'POST') return mutation as any;
      return {};
    });

    const view = render(<MySkillsTab />);
    fireEvent.change(await screen.findByLabelText('Proficiency for Account A TypeScript'), { target: { value: '3' } });
    userId = 'skills-user-b';
    view.rerender(<MySkillsTab />);
    expect(await screen.findByText('Account B Kotlin')).toBeTruthy();

    resolveMutation({ skills: [{
      id: 'record-a-updated', skill_id: 'skill-skills-user-a', proficiency_level: 3,
      name: 'Account A TypeScript', category: 'Languages'
    }] });

    await waitFor(() => expect(screen.queryByText('Account A TypeScript')).toBeNull());
    expect(screen.getByText('Account B Kotlin')).toBeTruthy();
    expect(refreshProfile).not.toHaveBeenCalled();
    expect(api).toHaveBeenCalledWith('/profile/skills', expect.objectContaining({ method: 'POST' }));
  });
});
