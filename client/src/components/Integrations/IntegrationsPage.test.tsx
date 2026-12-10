import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import IntegrationsPage from './IntegrationsPage';
import * as apiClient from '../../api/client';
import * as AuthContextModule from '../../context/AuthContext';

vi.mock('../../context/AuthContext', () => ({ useAuth: vi.fn() }));

describe('Integration account isolation', () => {
  afterEach(() => vi.restoreAllMocks());

  beforeEach(() => {
    vi.mocked(AuthContextModule.useAuth).mockReturnValue({ user: { id: 'user-a' } } as any);
  });

  it('clears the previous account integration and loads the newly authenticated account', async () => {
    let userId = 'user-a';
    vi.mocked(AuthContextModule.useAuth).mockImplementation(() => ({ user: { id: userId } } as any));
    const api = vi.spyOn(apiClient, 'api').mockImplementation(async () => ({
      integrations: [{
        provider: 'github',
        username: userId === 'user-a' ? 'account-a-gh' : 'account-b-gh',
        isConnected: true,
        data: { publicRepoCount: 1, totalStars: 0, totalForks: 0, topLanguages: [], recentRepositories: [] }
      }]
    }));

    const view = render(<IntegrationsPage />);
    expect(await screen.findByText('Viewing public profile @account-a-gh')).toBeTruthy();

    userId = 'user-b';
    view.rerender(<IntegrationsPage />);

    expect(await screen.findByText('Viewing public profile @account-b-gh')).toBeTruthy();
    expect(screen.queryByText('Viewing public profile @account-a-gh')).toBeNull();
    expect(api).toHaveBeenCalledTimes(2);
  });

  it('ignores a late response from the previous account after a switch', async () => {
    let userId = 'user-a';
    vi.mocked(AuthContextModule.useAuth).mockImplementation(() => ({ user: { id: userId } } as any));
    let resolveFirst!: (value: any) => void;
    const first = new Promise(resolve => { resolveFirst = resolve; });
    const api = vi.spyOn(apiClient, 'api')
      .mockImplementationOnce(() => first as any)
      .mockResolvedValueOnce({
        integrations: [{
          provider: 'github',
          username: 'account-b-gh',
          isConnected: true,
          data: { publicRepoCount: 2, totalStars: 4, totalForks: 1, topLanguages: [], recentRepositories: [] }
        }]
      } as any);

    const view = render(<IntegrationsPage />);
    userId = 'user-b';
    view.rerender(<IntegrationsPage />);
    expect(await screen.findByText('Viewing public profile @account-b-gh')).toBeTruthy();

    resolveFirst({
      integrations: [{
        provider: 'github',
        username: 'account-a-gh',
        isConnected: true,
        data: { publicRepoCount: 99, totalStars: 99, totalForks: 99, topLanguages: [], recentRepositories: [] }
      }]
    });

    await waitFor(() => expect(screen.queryByText('Viewing public profile @account-a-gh')).toBeNull());
    expect(screen.getByText('Viewing public profile @account-b-gh')).toBeTruthy();
    expect(api).toHaveBeenCalledTimes(2);
  });

  it('does not request or retain integrations when no user is authenticated', () => {
    vi.mocked(AuthContextModule.useAuth).mockReturnValue({ user: null } as any);
    const api = vi.spyOn(apiClient, 'api');
    render(<IntegrationsPage />);
    expect(api).not.toHaveBeenCalled();
    expect(screen.queryByText(/Viewing public profile/)).toBeNull();
  });
});
