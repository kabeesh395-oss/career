import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import LearningPage from './LearningPage';
import * as apiClient from '../../api/client';
import * as AuthContextModule from '../../context/AuthContext';

vi.mock('../../context/AuthContext', () => ({ useAuth: vi.fn() }));

describe('Learning progress journey', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    vi.mocked(AuthContextModule.useAuth).mockReturnValue({ user: { id: 'learning-user-a' } } as any);
    let status = 'not_started';
    vi.spyOn(apiClient, 'api').mockImplementation(async (endpoint: string, options?: any) => {
      if (endpoint === '/learning/resources') {
        return { resources: [{
          id: 'resource-typescript', title: 'TypeScript Handbook', category: 'Programming',
          provider: 'TypeScript', url: 'https://www.typescriptlang.org/docs/', estimated_minutes: 30,
          difficulty: 'beginner', skill_tags: 'TypeScript', is_verified: 1,
          user_status: status, user_progress: status === 'completed' ? 100 : status === 'started' ? 50 : 0
        }] };
      }
      if (endpoint === '/learning/progress' && options?.method === 'POST') {
        const body = JSON.parse(options.body);
        status = body.status;
        return { resource: { user_status: status, user_progress: status === 'completed' ? 100 : 50 } };
      }
      return {};
    });
  });

  afterEach(() => vi.restoreAllMocks());

  it('clears prior learning progress when the authenticated account changes', async () => {
    let userId = 'learning-user-a';
    vi.mocked(AuthContextModule.useAuth).mockImplementation(() => ({ user: { id: userId } } as any));
    const api = vi.spyOn(apiClient, 'api').mockImplementation(async (endpoint: string) => {
      if (endpoint === '/learning/resources') return { resources: [{
        id: `resource-${userId}`,
        title: userId === 'learning-user-a' ? 'Account A Learning' : 'Account B Learning',
        category: 'Programming', provider: 'Docs', url: 'https://example.test/docs',
        estimated_minutes: 20, difficulty: 'beginner', skill_tags: 'TypeScript',
        is_verified: 1, user_status: userId === 'learning-user-a' ? 'completed' : 'not_started',
        user_progress: userId === 'learning-user-a' ? 100 : 0
      }] };
      return {};
    });

    const view = render(<LearningPage />);
    expect(await screen.findByText('Account A Learning')).toBeTruthy();
    userId = 'learning-user-b';
    view.rerender(<LearningPage />);
    expect(await screen.findByText('Account B Learning')).toBeTruthy();
    expect(screen.queryByText('Account A Learning')).toBeNull();
    expect(api).toHaveBeenCalledTimes(2);
  });

  it('ignores a progress response returned after the account changes', async () => {
    let userId = 'learning-user-a';
    vi.mocked(AuthContextModule.useAuth).mockImplementation(() => ({ user: { id: userId } } as any));
    let resolveProgress!: (value: any) => void;
    const progress = new Promise(resolve => { resolveProgress = resolve; });
    const api = vi.spyOn(apiClient, 'api').mockImplementation(async (endpoint: string, options?: any) => {
      if (endpoint === '/learning/resources') return { resources: [{
        id: `resource-${userId}`,
        title: userId === 'learning-user-a' ? 'Account A Learning' : 'Account B Learning',
        category: 'Programming', provider: 'Docs', url: 'https://example.test/docs',
        estimated_minutes: 20, difficulty: 'beginner', skill_tags: 'TypeScript',
        is_verified: 1, user_status: 'not_started', user_progress: 0
      }] };
      if (endpoint === '/learning/progress' && options?.method === 'POST') return progress as any;
      return {};
    });

    const view = render(<LearningPage />);
    fireEvent.click(await screen.findByRole('button', { name: 'Start Learning' }));
    userId = 'learning-user-b';
    view.rerender(<LearningPage />);
    expect(await screen.findByText('Account B Learning')).toBeTruthy();
    resolveProgress({ resource: { user_status: 'started', user_progress: 50 } });

    await waitFor(() => expect(screen.getByRole('button', { name: 'Start Learning' })).toBeTruthy());
    expect(screen.getByText('Account B Learning')).toBeTruthy();
    expect(api).toHaveBeenCalledWith('/learning/progress', expect.objectContaining({ method: 'POST' }));
  });

  it('persists start and completion actions and updates the selected filter', async () => {
    render(<LearningPage />);
    fireEvent.click(await screen.findByRole('button', { name: 'Start Learning' }));
    fireEvent.click(await screen.findByRole('button', { name: 'Mark Complete ✓' }));

    await waitFor(() => {
      expect(apiClient.api).toHaveBeenCalledWith('/learning/progress', expect.objectContaining({
        method: 'POST',
        body: JSON.stringify({ resourceId: 'resource-typescript', status: 'completed' })
      }));
    });
    expect(screen.getByText('Completed ✓')).toBeTruthy();
    fireEvent.click(screen.getByRole('button', { name: 'Completed (1)' }));
    expect(screen.getByText('TypeScript Handbook ↗')).toBeTruthy();
  });
});
