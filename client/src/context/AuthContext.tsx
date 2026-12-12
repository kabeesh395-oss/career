import React, { createContext, useContext, useState, useEffect, useCallback, useRef } from 'react';
import { api, setToken, clearToken, isNativePlatform } from '../api/client';

interface User {
  id: string;
  email: string;
  fullName: string;
  role: string;
  avatarUrl?: string;
  createdAt?: string;
}

interface Profile {
  id: string;
  user_id: string;
  headline: string;
  bio: string;
  location: string;
  education: string;
  experience_years: number;
  target_role: string;
  target_industry: string;
  target_salary: string;
  current_readiness_score: number;
  onboarding_completed: number;
}

interface AuthContextValue {
  user: User | null;
  profile: Profile | null;
  loading: boolean;
  login: (email: string, password: string) => Promise<void>;
  signup: (email: string, password: string, fullName: string) => Promise<void>;
  logout: () => Promise<void>;
  refreshProfile: () => Promise<boolean>;
}

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: React.ReactNode }) {
  const [user, setUser] = useState<User | null>(null);
  const [profile, setProfile] = useState<Profile | null>(null);
  const [loading, setLoading] = useState(true);
  // Prevent late auth/profile responses from restoring a session after logout or replacing a newer login.
  const sessionEpoch = useRef(0);

  const restoreSession = useCallback(async () => {
    const requestEpoch = sessionEpoch.current;
    if (!isNativePlatform() && localStorage.getItem('cp_logout_pending') === '1') {
      try {
        await api('/auth/logout', { method: 'POST' });
        if (requestEpoch === sessionEpoch.current) localStorage.removeItem('cp_logout_pending');
      } catch (error) {
        if (requestEpoch === sessionEpoch.current && error instanceof Error && error.message.includes('Session expired')) {
          localStorage.removeItem('cp_logout_pending');
        }
      } finally {
        if (requestEpoch === sessionEpoch.current) {
          setUser(null);
          setProfile(null);
          setLoading(false);
        }
      }
      return;
    }
    try {
      const data = await api('/auth/me');
      if (requestEpoch !== sessionEpoch.current) return;
      setUser(data.user);
      setProfile(data.profile);
    } catch {
      if (requestEpoch !== sessionEpoch.current) return;
      clearToken();
      setUser(null);
      setProfile(null);
    } finally {
      if (requestEpoch === sessionEpoch.current) setLoading(false);
    }
  }, []);

  useEffect(() => {
    const handleUnauthorized = () => {
      sessionEpoch.current += 1;
      clearToken();
      setUser(null);
      setProfile(null);
      setLoading(false);
    };

    window.addEventListener('auth:unauthorized', handleUnauthorized);

    restoreSession();

    return () => {
      window.removeEventListener('auth:unauthorized', handleUnauthorized);
    };
  }, [restoreSession]);

  const login = async (email: string, password: string) => {
    const requestEpoch = ++sessionEpoch.current;
    const data = await api('/auth/login', {
      method: 'POST',
      body: JSON.stringify({ email, password }),
    });
    if (requestEpoch !== sessionEpoch.current) return;
    if (data.token) setToken(data.token);
    if (!isNativePlatform()) localStorage.removeItem('cp_logout_pending');
    setLoading(true);
    setLoading(true);
    setProfile(null);
    setUser(data.user);
    await restoreSession();
  };

  const signup = async (email: string, password: string, fullName: string) => {
    const requestEpoch = ++sessionEpoch.current;
    const data = await api('/auth/signup', {
      method: 'POST',
      body: JSON.stringify({ email, password, fullName }),
    });
    if (requestEpoch !== sessionEpoch.current) return;
    if (data.token) setToken(data.token);
    if (!isNativePlatform()) localStorage.removeItem('cp_logout_pending');
    setProfile(null);
    setUser(data.user);
    await restoreSession();
  };

  const logout = async () => {
    const requestEpoch = ++sessionEpoch.current;
    try {
      await api('/auth/logout', { method: 'POST' });
      if (requestEpoch === sessionEpoch.current && !isNativePlatform()) localStorage.removeItem('cp_logout_pending');
    } catch {
      // A browser keeps an offline logout intent until its HttpOnly cookie can be revoked.
      if (requestEpoch === sessionEpoch.current && !isNativePlatform()) localStorage.setItem('cp_logout_pending', '1');
    } finally {
      if (requestEpoch !== sessionEpoch.current) return;
      clearToken();
      setUser(null);
      setProfile(null);
      if (typeof window !== 'undefined') {
        window.location.hash = '';
      }
    }
  };

  const refreshProfile = async (): Promise<boolean> => {
    const requestEpoch = sessionEpoch.current;
    try {
      const data = await api('/auth/me');
      if (requestEpoch !== sessionEpoch.current) return false;
      setUser(data.user);
      setProfile(data.profile);
      return true;
    } catch {
      return false;
    }
  };

  return (
    <AuthContext.Provider value={{ user, profile, loading, login, signup, logout, refreshProfile }}>
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth() {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be used within AuthProvider');
  return ctx;
}
