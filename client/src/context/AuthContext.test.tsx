import { describe, it, expect, vi, beforeEach } from 'vitest';
import { renderHook, act, waitFor } from '@testing-library/react';
import type { ReactNode } from 'react';
import { AuthProvider, useAuth } from './AuthContext';
import * as apiClient from '../api/client';

// Mock the apiClient module
vi.mock('../api/client', () => ({
  api: vi.fn(),
  setToken: vi.fn((token: string) => localStorage.setItem('cp_token', token)),
  clearToken: vi.fn(() => localStorage.removeItem('cp_token')),
  isNativePlatform: vi.fn(() => false),
  getApiBase: vi.fn(() => '/api'),
}));

const mockUser = {
  id: 'usr_test123',
  email: 'candidate@test.com',
  fullName: 'Morgan Test',
  role: 'user',
};

const mockProfile = {
  id: 'prof_test123',
  user_id: 'usr_test123',
  headline: 'Senior Engineer',
  bio: 'Passionate builder',
  location: 'San Francisco, CA',
  education: 'BS CS',
  experience_years: 5,
  target_role: 'Lead Architect',
  target_industry: 'Cloud Infrastructure',
  target_salary: '$200,000',
  current_readiness_score: 85,
  onboarding_completed: 1,
};

const Wrapper = ({ children }: { children: ReactNode }) => (
  <AuthProvider>{children}</AuthProvider>
);

describe('AuthContext & AuthProvider', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    localStorage.clear();
  });

  it('throws an error if useAuth is used outside of AuthProvider', () => {
    const originalConsoleError = console.error;
    console.error = () => {};
    try {
      expect(() => renderHook(() => useAuth())).toThrow('useAuth must be used within AuthProvider');
    } finally {
      console.error = originalConsoleError;
    }
  });

  it('initializes with loading: false and user: null when no browser session cookie is present', async () => {
    (apiClient.api as any).mockRejectedValueOnce(new Error('Session expired'));
    const { result } = renderHook(() => useAuth(), { wrapper: Wrapper });

    await waitFor(() => {
      expect(result.current.loading).toBe(false);
    });

    expect(result.current.user).toBeNull();
    expect(result.current.profile).toBeNull();
    expect(apiClient.api).toHaveBeenCalledWith('/auth/me');
  });

  it('restores user session automatically if a token exists in localStorage', async () => {
    localStorage.setItem('cp_token', 'valid_test_jwt_token');

    (apiClient.api as any).mockResolvedValueOnce({
      user: mockUser,
      profile: mockProfile,
    });

    const { result } = renderHook(() => useAuth(), { wrapper: Wrapper });

    expect(result.current.loading).toBe(true);

    await waitFor(() => {
      expect(result.current.loading).toBe(false);
    });

    expect(apiClient.api).toHaveBeenCalledWith('/auth/me');
    expect(result.current.user).toEqual(mockUser);
    expect(result.current.profile).toEqual(mockProfile);
  });

  it('clears token and resets user state if session restoration fails (e.g. 401 or network error)', async () => {
    localStorage.setItem('cp_token', 'expired_test_jwt_token');

    (apiClient.api as any).mockRejectedValueOnce(new Error('Session expired'));

    const { result } = renderHook(() => useAuth(), { wrapper: Wrapper });

    await waitFor(() => {
      expect(result.current.loading).toBe(false);
    });

    expect(apiClient.clearToken).toHaveBeenCalled();
    expect(localStorage.getItem('cp_token')).toBeNull();
    expect(localStorage.getItem('cp_logout_pending')).toBeNull();
    expect(result.current.user).toBeNull();
    expect(result.current.profile).toBeNull();
  });

  it('handles login successfully, sets token, and restores profile', async () => {
    (apiClient.api as any)
      .mockRejectedValueOnce(new Error('No existing session'))
      .mockResolvedValueOnce({
        token: 'auth_jwt_token_123',
        user: mockUser,
      })
      .mockResolvedValueOnce({
        user: mockUser,
        profile: mockProfile,
      });

    const { result } = renderHook(() => useAuth(), { wrapper: Wrapper });

    await waitFor(() => {
      expect(result.current.loading).toBe(false);
    });

    await act(async () => {
      await result.current.login('candidate@test.com', 'password123');
    });

    expect(apiClient.api).toHaveBeenCalledWith('/auth/login', {
      method: 'POST',
      body: JSON.stringify({ email: 'candidate@test.com', password: 'password123' }),
    });

    expect(apiClient.setToken).toHaveBeenCalledWith('auth_jwt_token_123');
    expect(result.current.user).toEqual(mockUser);
    expect(result.current.profile).toEqual(mockProfile);
  });

  it('propagates error when login fails', async () => {
    (apiClient.api as any)
      .mockRejectedValueOnce(new Error('No existing session'))
      .mockRejectedValueOnce(new Error('Invalid email or password'));

    const { result } = renderHook(() => useAuth(), { wrapper: Wrapper });

    await waitFor(() => {
      expect(result.current.loading).toBe(false);
    });

    await expect(
      act(async () => {
        await result.current.login('candidate@test.com', 'wrongpassword');
      })
    ).rejects.toThrow('Invalid email or password');

    expect(result.current.user).toBeNull();
  });

  it('handles signup successfully, sets token, and restores profile', async () => {
    localStorage.setItem('cp_logout_pending', '1');
    (apiClient.api as any)
      .mockRejectedValueOnce(new Error('No existing session'))
      .mockResolvedValueOnce({
        token: 'new_jwt_signup_token',
        user: mockUser,
      })
      .mockResolvedValueOnce({
        user: mockUser,
        profile: mockProfile,
      });

    const { result } = renderHook(() => useAuth(), { wrapper: Wrapper });

    await waitFor(() => {
      expect(result.current.loading).toBe(false);
    });

    await act(async () => {
      await result.current.signup('candidate@test.com', 'password123', 'Morgan Test');
    });

    expect(apiClient.api).toHaveBeenCalledWith('/auth/signup', {
      method: 'POST',
      body: JSON.stringify({
        email: 'candidate@test.com',
        password: 'password123',
        fullName: 'Morgan Test',
      }),
    });

    expect(apiClient.setToken).toHaveBeenCalledWith('new_jwt_signup_token');
    expect(localStorage.getItem('cp_logout_pending')).toBeNull();
    expect(result.current.user).toEqual(mockUser);
    expect(result.current.profile).toEqual(mockProfile);
  });

  it('clears the previous account profile while the newly authenticated profile is loading', async () => {
    const nextUser = { ...mockUser, id: 'usr_second', email: 'second@test.com', fullName: 'Second Account' };
    const nextProfile = { ...mockProfile, id: 'prof_second', user_id: 'usr_second', target_role: 'Android Developer' };
    let meCalls = 0;
    let resolveNextProfile: ((value: any) => void) | undefined;
    (apiClient.api as any).mockImplementation((endpoint: string) => {
      if (endpoint === '/auth/me') {
        meCalls += 1;
        if (meCalls === 1) return Promise.resolve({ user: mockUser, profile: mockProfile });
        return new Promise(resolve => { resolveNextProfile = resolve; });
      }
      if (endpoint === '/auth/login') return Promise.resolve({ token: 'second-token', user: nextUser });
      return Promise.resolve({});
    });

    const { result } = renderHook(() => useAuth(), { wrapper: Wrapper });
    await waitFor(() => expect(result.current.profile).toEqual(mockProfile));

    let loginPromise!: Promise<void>;
    act(() => { loginPromise = result.current.login('second@test.com', 'password123'); });
    await waitFor(() => {
      expect(result.current.user).toEqual(nextUser);
      expect(result.current.profile).toBeNull();
      expect(result.current.loading).toBe(true);
      expect(resolveNextProfile).toBeTypeOf('function');
    });

    await act(async () => {
      resolveNextProfile?.({ user: nextUser, profile: nextProfile });
      await loginPromise;
    });
    expect(result.current.profile).toEqual(nextProfile);
  });

  it('does not let a late session-restore response resurrect a user after logout', async () => {
    let resolveRestore: ((value: any) => void) | undefined;
    (apiClient.api as any).mockImplementation((endpoint: string) => {
      if (endpoint === '/auth/me') {
        return new Promise(resolve => { resolveRestore = resolve; });
      }
      if (endpoint === '/auth/logout') return Promise.resolve({ success: true });
      return Promise.resolve({});
    });

    const { result } = renderHook(() => useAuth(), { wrapper: Wrapper });
    await waitFor(() => expect(resolveRestore).toBeTypeOf('function'));

    await act(async () => {
      await result.current.logout();
    });
    expect(result.current.user).toBeNull();
    expect(result.current.profile).toBeNull();

    await act(async () => {
      resolveRestore?.({ user: mockUser, profile: mockProfile });
    });
    expect(result.current.user).toBeNull();
    expect(result.current.profile).toBeNull();
  });

  it('does not persist a stale offline-logout intent after a newer login', async () => {
    let rejectLogout: ((reason?: any) => void) | undefined;
    (apiClient.api as any).mockImplementation((endpoint: string) => {
      if (endpoint === '/auth/me') return Promise.resolve({ user: mockUser, profile: mockProfile });
      if (endpoint === '/auth/logout') return new Promise((_, reject) => { rejectLogout = reject; });
      if (endpoint === '/auth/login') return Promise.resolve({ token: 'new-session-token', user: mockUser });
      return Promise.resolve({});
    });

    const { result } = renderHook(() => useAuth(), { wrapper: Wrapper });
    await waitFor(() => expect(result.current.user).toEqual(mockUser));

    let pendingLogout!: Promise<void>;
    act(() => { pendingLogout = result.current.logout(); });
    await waitFor(() => expect(rejectLogout).toBeTypeOf('function'));

    await act(async () => {
      await result.current.login('candidate@test.com', 'password123');
    });
    expect(result.current.user).toEqual(mockUser);

    await act(async () => {
      rejectLogout?.(new Error('Network unavailable'));
      await pendingLogout;
    });

    expect(localStorage.getItem('cp_logout_pending')).toBeNull();
    expect(result.current.user).toEqual(mockUser);
  });

  it('revokes the server session before clearing local authentication state', async () => {
    localStorage.setItem('cp_token', 'active_token');
    localStorage.setItem('cp_logout_pending', '1');

    (apiClient.api as any).mockImplementation(async (endpoint: string, options?: RequestInit) => {
      if (endpoint === '/auth/logout') {
        expect(options).toEqual({ method: 'POST' });
        expect(localStorage.getItem('cp_token')).toBe('active_token');
        return { success: true };
      }
      return { user: mockUser, profile: mockProfile };
    });

    const { result } = renderHook(() => useAuth(), { wrapper: Wrapper });

    await waitFor(() => {
      expect(result.current.user).toEqual(mockUser);
    });

    await act(async () => {
      await result.current.logout();
    });

    expect(apiClient.api).toHaveBeenLastCalledWith('/auth/logout', { method: 'POST' });
    expect(apiClient.clearToken).toHaveBeenCalled();
    expect(localStorage.getItem('cp_token')).toBeNull();
    expect(result.current.user).toBeNull();
    expect(result.current.profile).toBeNull();
  });

  it('clears local authentication state when the server logout request fails', async () => {
    localStorage.setItem('cp_token', 'active_token');

    (apiClient.api as any).mockImplementation(async (endpoint: string) => {
      if (endpoint === '/auth/logout') throw new Error('Network unavailable');
      return { user: mockUser, profile: mockProfile };
    });

    const { result } = renderHook(() => useAuth(), { wrapper: Wrapper });
    await waitFor(() => expect(result.current.user).toEqual(mockUser));

    await expect(act(async () => {
      await result.current.logout();
    })).resolves.toBeUndefined();

    expect(apiClient.api).toHaveBeenLastCalledWith('/auth/logout', { method: 'POST' });
    expect(apiClient.clearToken).toHaveBeenCalled();
    expect(localStorage.getItem('cp_token')).toBeNull();
    expect(localStorage.getItem('cp_logout_pending')).toBe('1');
    expect(result.current.user).toBeNull();
    expect(result.current.profile).toBeNull();
  });

  it('refreshProfile re-fetches latest user profile data without crashing on error', async () => {
    const updatedProfile = {
      ...mockProfile,
      current_readiness_score: 95,
      target_role: 'VP of Engineering',
    };

    (apiClient.api as any)
      .mockResolvedValueOnce({
        user: mockUser,
        profile: mockProfile,
      })
      .mockResolvedValueOnce({
        user: mockUser,
        profile: updatedProfile,
      })
      .mockRejectedValueOnce(new Error('Network error on refresh'));

    localStorage.setItem('cp_token', 'valid_token');

    const { result } = renderHook(() => useAuth(), { wrapper: Wrapper });

    await waitFor(() => {
      expect(result.current.profile).toEqual(mockProfile);
    });

    // Refresh successfully
    await act(async () => {
      await result.current.refreshProfile();
    });
    expect(result.current.profile?.target_role).toBe('VP of Engineering');
    expect(result.current.profile?.current_readiness_score).toBe(95);

    // Refresh failure is caught gracefully (no unhandled rejection)
    await act(async () => {
      await result.current.refreshProfile();
    });
    // Values remain preserved
    expect(result.current.profile?.target_role).toBe('VP of Engineering');
  });
});
