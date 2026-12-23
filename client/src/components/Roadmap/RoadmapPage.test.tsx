import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import RoadmapPage from './RoadmapPage';
import * as apiClient from '../../api/client';
import * as AuthContextModule from '../../context/AuthContext';

vi.mock('../../context/AuthContext', () => ({ useAuth: vi.fn() }));

describe('Career roadmap journey', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    vi.mocked(AuthContextModule.useAuth).mockReturnValue({ user: { id: 'roadmap-user-a' } } as any);
    const initialItem = {
      id: 'milestone-1', title: 'Build a tested REST API', description: 'Create a small API and add tests.',
      phase_number: 1, phase_title: 'Foundation', status: 'pending', estimated_hours: 4,
      skill: 'Backend', why_it_matters: 'Demonstrates practical backend skills.',
      learning_objective: 'Understand API contracts.', practice_suggestion: 'Add request validation.'
    };
    vi.spyOn(apiClient, 'api').mockImplementation(async (endpoint: string, options?: any) => {
      if (endpoint === '/roadmap') return {
        roadmap: { id: 'roadmap-1', title: 'Backend Engineer Roadmap', target_role: 'Backend Engineer', progress_percent: 0, completed_tasks: 0, total_tasks: 1 },
        items: [initialItem]
      };
      if (endpoint === '/roadmap/items/milestone-1' && options?.method === 'PATCH') return {
        item: { ...initialItem, status: 'completed' },
        roadmap: { id: 'roadmap-1', title: 'Backend Engineer Roadmap', target_role: 'Backend Engineer', progress_percent: 100, completed_tasks: 1, total_tasks: 1 }
      };
      if (endpoint === '/roadmap/generate' && options?.method === 'POST') return {
        roadmap: { id: 'roadmap-2', title: 'Updated Backend Roadmap', target_role: 'Backend Engineer', progress_percent: 0, completed_tasks: 0, total_tasks: 1 },
        items: [{ ...initialItem, id: 'milestone-2', title: 'Add API authentication' }]
      };
      return {};
    });
  });

  afterEach(() => vi.restoreAllMocks());

  it('clears prior roadmap milestones when the authenticated account changes', async () => {
    let userId = 'roadmap-user-a';
    vi.mocked(AuthContextModule.useAuth).mockImplementation(() => ({ user: { id: userId } } as any));
    const api = vi.spyOn(apiClient, 'api').mockImplementation(async (endpoint: string) => {
      if (endpoint === '/roadmap') return {
        roadmap: { id: `roadmap-${userId}`, title: userId === 'roadmap-user-a' ? 'Account A Roadmap' : 'Account B Roadmap', progress_percent: 0, completed_tasks: 0, total_tasks: 1 },
        items: [{ id: `milestone-${userId}`, title: userId === 'roadmap-user-a' ? 'Account A Milestone' : 'Account B Milestone', phase_number: 1, phase_title: 'Foundation', status: 'pending' }]
      };
      return {};
    });

    const view = render(<RoadmapPage />);
    expect(await screen.findByText(/Account A Roadmap/)).toBeTruthy();
    expect(screen.getByText('Account A Milestone')).toBeTruthy();
    userId = 'roadmap-user-b';
    view.rerender(<RoadmapPage />);
    expect(await screen.findByText(/Account B Roadmap/)).toBeTruthy();
    expect(screen.getByText('Account B Milestone')).toBeTruthy();
    expect(screen.queryByText('Account A Milestone')).toBeNull();
    expect(api).toHaveBeenCalledTimes(2);
  });

  it('does not apply a previous account roadmap generation after switching accounts', async () => {
    let userId = 'roadmap-user-a';
    let resolveGeneration: ((value: any) => void) | undefined;
    vi.mocked(AuthContextModule.useAuth).mockImplementation(() => ({ user: { id: userId } } as any));
    vi.spyOn(apiClient, 'api').mockImplementation(async (endpoint: string) => {
      if (endpoint === '/roadmap') return {
        roadmap: { id: userId, title: userId === 'roadmap-user-a' ? 'Account A Roadmap' : 'Account B Roadmap', progress_percent: 0, completed_tasks: 0, total_tasks: 0 },
        items: []
      };
      if (endpoint === '/roadmap/generate') return await new Promise(resolve => { resolveGeneration = resolve; });
      return {};
    });

    const view = render(<RoadmapPage />);
    expect(await screen.findByText(/Account A Roadmap/)).toBeTruthy();
    fireEvent.click(screen.getByRole('button', { name: 'Regenerate from Gaps' }));
    await waitFor(() => expect(resolveGeneration).toBeTypeOf('function'));

    userId = 'roadmap-user-b';
    view.rerender(<RoadmapPage />);
    expect(await screen.findByText(/Account B Roadmap/)).toBeTruthy();
    resolveGeneration?.({
      roadmap: { id: 'old-account', title: 'Stale Account A Result', progress_percent: 100, completed_tasks: 1, total_tasks: 1 },
      items: []
    });
    await waitFor(() => expect(screen.queryByText(/Stale Account A Result/)).toBeNull());
    expect(screen.getByText(/Account B Roadmap/)).toBeTruthy();
  });

  it('loads persisted milestones, expands guidance, toggles completion and regenerates from gaps', async () => {
    render(<RoadmapPage />);
    expect(await screen.findByText('Build a tested REST API')).toBeTruthy();
    fireEvent.click(screen.getByRole('button', { name: 'Details ▼' }));
    expect(screen.getByText('Demonstrates practical backend skills.')).toBeTruthy();

    fireEvent.click(screen.getByRole('button', { name: 'Mark Build a tested REST API completed' }));
    await waitFor(() => {
      expect(apiClient.api).toHaveBeenCalledWith('/roadmap/items/milestone-1', expect.objectContaining({ method: 'PATCH' }));
      expect(screen.getByRole('button', { name: 'Mark Build a tested REST API pending' })).toBeTruthy();
    });

    fireEvent.click(screen.getByRole('button', { name: 'Regenerate from Gaps' }));
    await waitFor(() => {
      expect(apiClient.api).toHaveBeenCalledWith('/roadmap/generate', expect.objectContaining({ method: 'POST' }));
      expect(screen.getByText('Add API authentication')).toBeTruthy();
    });
  });
});
