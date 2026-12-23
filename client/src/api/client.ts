import { Capacitor } from '@capacitor/core';

export function getApiBase(): string {
  const custom = localStorage.getItem('cp_api_url');
  if (custom) return custom;
  const envUrl = (import.meta as any).env?.VITE_API_URL;
  if (envUrl) return envUrl;
  if (Capacitor.isNativePlatform()) return 'http://10.0.2.2:5000/api';
  return '/api';
}

export function isNativePlatform(): boolean { return Capacitor.isNativePlatform(); }

function getToken(): string | null {
  return isNativePlatform() ? localStorage.getItem('cp_token') : null;
}

function getCsrfToken(): string | null {
  if (typeof sessionStorage !== 'undefined') {
    const stored = sessionStorage.getItem('cp_csrf_token');
    if (stored) return stored;
  }
  if (typeof document === 'undefined') return null;
  const entry = document.cookie.split(';').map(value => value.trim()).find(value => value.startsWith('cp_csrf='));
  if (!entry) return null;
  try { return decodeURIComponent(entry.slice('cp_csrf='.length)); }
  catch { return null; }
}

function captureCsrfToken(response: Response): void {
  const token = response.headers.get('x-csrf-token');
  if (token && typeof sessionStorage !== 'undefined') sessionStorage.setItem('cp_csrf_token', token);
}

export function setToken(token: string) {
  if (isNativePlatform()) localStorage.setItem('cp_token', token);
}

export function clearToken() {
  localStorage.removeItem('cp_token');
  if (typeof sessionStorage !== 'undefined') sessionStorage.removeItem('cp_csrf_token');
}

export async function api<T = any>(
  endpoint: string,
  options: RequestInit = {}
): Promise<T> {
  const token = getToken();
  const headers: Record<string, string> = {
    ...(options.headers as Record<string, string> || {}),
  };

  if (token) headers['Authorization'] = `Bearer ${token}`;
  if (isNativePlatform()) headers['X-Client-Platform'] = 'native';
  const csrfToken = getCsrfToken();
  if (csrfToken) headers['X-CSRF-Token'] = csrfToken;

  // Don't set Content-Type for FormData (browser sets boundary automatically)
  if (!(options.body instanceof FormData)) {
    headers['Content-Type'] = 'application/json';
  }

  const res = await fetch(`${getApiBase()}${endpoint}`, {
    ...options,
    credentials: 'include',
    headers,
  });

  captureCsrfToken(res);

  if (res.status === 401) {
    clearToken();
    if (typeof window !== 'undefined') {
      window.dispatchEvent(new CustomEvent('auth:unauthorized'));
      window.location.hash = '';
    }
    throw new Error('Session expired. Please log in again.');
  }

  if (res.status === 429) {
    let msg = 'Too many requests. Please wait a moment before trying again.';
    try {
      const errData = await res.json();
      if (errData?.error) msg = typeof errData.error === 'string' ? errData.error : errData.error.message || msg;
      else if (errData?.message) msg = errData.message;
    } catch { /* empty */ }
    throw new Error(msg);
  }

  if (!res.ok) {
    let errorMessage = `API request failed with status ${res.status}`;
    try {
      const errData = await res.json();
      if (errData?.error?.message) {
        errorMessage = errData.error.message;
      }
    } catch {
      // ignore
    }
    throw new Error(errorMessage);
  }

  const data = await res.json();
  return data as T;
}

export async function apiBlob(endpoint: string): Promise<Blob> {
  const token = getToken();
  const headers: Record<string, string> = {};
  if (token) headers.Authorization = `Bearer ${token}`;
  if (isNativePlatform()) headers['X-Client-Platform'] = 'native';
  const csrfToken = getCsrfToken();
  if (csrfToken) headers['X-CSRF-Token'] = csrfToken;

  const response = await fetch(`${getApiBase()}${endpoint}`, { method: 'GET', credentials: 'include', headers });
  captureCsrfToken(response);
  if (response.status === 401) {
    clearToken();
    if (typeof window !== 'undefined') {
      window.dispatchEvent(new CustomEvent('auth:unauthorized'));
      window.location.hash = '';
    }
    throw new Error('Session expired. Please log in again.');
  }
  if (!response.ok) {
    let message = `Export failed with status ${response.status}.`;
    try {
      const payload = await response.json();
      message = payload?.error?.message || payload?.message || message;
    } catch { /* keep generic status message */ }
    throw new Error(message);
  }
  return response.blob();
}
