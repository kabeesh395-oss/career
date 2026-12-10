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
    expect(await screen.findByText(/Account A Learning/)).toBeTruthy();
    userId = 'learning-user-b';
    view.rerender(<LearningPage />);
    expect(await screen.findByText(/Account B Learning/)).toBeTruthy();
    expect(screen.queryByText(/Account A Learning/)).toBeNull();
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
    expect(await screen.findByText(/Account B Learning/)).toBeTruthy();
    resolveProgress({ resource: { user_status: 'started', user_progress: 50 } });

    await waitFor(() => expect(screen.getByRole('button', { name: 'Start Learning' })).toBeTruthy());
    expect(screen.getByText('Account B Learning')).toBeTruthy();
    expect(api).toHaveBeenCalledWith('/learning/progress', expect.objectContaining({ method: 'POST' }));
  });

  it('creates a dated sprint, derives progress from completed resources, and confirms deletion', async () => {
    let resourceStatus = 'not_started';
    let sprints: any[] = [];
    const resource = {
      id: 'resource-typescript', title: 'TypeScript Handbook', category: 'Programming',
      provider: 'TypeScript', url: 'https://www.typescriptlang.org/docs/', estimated_minutes: 30,
      difficulty: 'beginner', skill_tags: 'TypeScript', is_verified: 1,
      user_status: resourceStatus, user_progress: 0
    };
    const api = vi.mocked(apiClient.api);
    api.mockImplementation(async (endpoint: string, options?: any) => {
      if (endpoint === '/learning/resources') return { resources: [{ ...resource, user_status: resourceStatus, user_progress: resourceStatus === 'completed' ? 100 : resourceStatus === 'started' ? 50 : 0 }] };
      if (endpoint === '/learning/sprints' && (!options || options.method === 'GET')) return { sprints };
      if (endpoint === '/learning/sprints' && options?.method === 'POST') {
        const body = JSON.parse(options.body);
        const sprint = {
          id: 'sprint-1', title: body.title, goal: body.goal,
          start_date: body.startDate, end_date: body.endDate, target_hours: body.targetHours,
          status: 'active', progress_percent: 0, completed_count: 0, resource_count: 1,
          resources: [{ ...resource, user_status: 'not_started', user_progress: 0 }]
        };
        sprints = [sprint];
        return { sprint };
      }
      if (endpoint === '/learning/progress' && options?.method === 'POST') {
        resourceStatus = JSON.parse(options.body).status;
        return { resource: { user_status: resourceStatus, user_progress: resourceStatus === 'completed' ? 100 : 50 } };
      }
      if (endpoint === '/learning/sprints/sprint-1' && options?.method === 'DELETE') {
        sprints = [];
        return { success: true };
      }
      return {};
    });

    render(<LearningPage />);
    fireEvent.click(await screen.findByRole('button', { name: 'Create Learning Sprint' }));
    fireEvent.change(screen.getByLabelText('Sprint title'), { target: { value: 'Two-week TypeScript sprint' } });
    fireEvent.change(screen.getByLabelText('Sprint goal'), { target: { value: 'Build a typed API and test it.' } });
    fireEvent.change(screen.getByLabelText('Start date'), { target: { value: '2026-12-10' } });
    fireEvent.change(screen.getByLabelText('End date'), { target: { value: '2026-12-24' } });
    fireEvent.change(screen.getByLabelText('Target hours'), { target: { value: '8' } });
    fireEvent.click(screen.getByLabelText('TypeScript Handbook'));
    fireEvent.click(screen.getByRole('button', { name: 'Save Sprint' }));

    expect(await screen.findByText('Two-week TypeScript sprint')).toBeTruthy();
    expect(api).toHaveBeenCalledWith('/learning/sprints', expect.objectContaining({
      method: 'POST',
      body: JSON.stringify({
        title: 'Two-week TypeScript sprint', goal: 'Build a typed API and test it.',
        startDate: '2026-12-10', endDate: '2026-12-24', targetHours: 8,
        resourceIds: ['resource-typescript']
      })
    }));

    fireEvent.click(screen.getByRole('button', { name: 'Start Learning' }));
    const progress = screen.getByRole('progressbar', { name: 'Two-week TypeScript sprint completion' });
    await waitFor(() => expect(progress.getAttribute('aria-valuenow')).toBe('50'));
    fireEvent.click(await screen.findByRole('button', { name: 'Mark Complete ✓' }));
    await waitFor(() => expect(progress.getAttribute('aria-valuenow')).toBe('100'));
    expect(screen.getByText('1/1 complete')).toBeTruthy();

    fireEvent.click(screen.getByRole('button', { name: 'Delete Sprint' }));
    fireEvent.click(screen.getByRole('button', { name: 'Cancel' }));
    expect(screen.getByText('Two-week TypeScript sprint')).toBeTruthy();
    expect(api).not.toHaveBeenCalledWith('/learning/sprints/sprint-1', expect.objectContaining({ method: 'DELETE' }));

    fireEvent.click(screen.getByRole('button', { name: 'Delete Sprint' }));
    fireEvent.click(screen.getByRole('button', { name: 'Confirm delete' }));
    await waitFor(() => expect(screen.getByText(/No learning sprints yet/)).toBeTruthy());
    expect(api).toHaveBeenCalledWith('/learning/sprints/sprint-1', expect.objectContaining({ method: 'DELETE' }));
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
