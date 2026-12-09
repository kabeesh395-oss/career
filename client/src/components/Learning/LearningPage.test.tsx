import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import LearningPage from './LearningPage';
import * as apiClient from '../../api/client';

describe('Learning progress journey', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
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
