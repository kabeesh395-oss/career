import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import ProfilePage from './ProfilePage';
import * as apiClient from '../../api/client';

vi.mock('../../context/AuthContext', () => ({
  useAuth: () => ({
    user: { fullName: 'Test Candidate', email: 'candidate@example.test' },
    profile: {
      headline: 'Current headline', bio: 'Existing professional summary.',
      location: 'Coimbatore, India', education: 'B.Tech AIML',
      experience_years: 0, target_role: 'Junior AI Engineer',
      target_industry: 'AI', target_salary: '₹8–10 LPA'
    },
    refreshProfile: vi.fn(),
    logout: vi.fn()
  })
}));

vi.mock('../../context/ThemeContext', () => ({
  useTheme: () => ({ theme: 'dark', setTheme: vi.fn(), isDark: true })
}));

describe('Profile editing journey', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    vi.spyOn(apiClient, 'api').mockResolvedValue({ success: true });
  });

  afterEach(() => vi.restoreAllMocks());

  it('requires the current password and DELETE phrase before account erasure', async () => {
    const api = vi.spyOn(apiClient, 'api').mockResolvedValue({ success: true });
    render(<ProfilePage />);
    fireEvent.click(screen.getByRole('button', { name: /Delete Account/ }));

    const confirm = screen.getByRole('button', { name: 'Permanently Delete Everything' }) as HTMLButtonElement;
    expect(confirm.disabled).toBe(true);
    fireEvent.change(screen.getByPlaceholderText('Current account password'), { target: { value: 'SecurePassword123' } });
    fireEvent.change(screen.getByPlaceholderText('Type DELETE'), { target: { value: 'DELETE' } });
    expect(confirm.disabled).toBe(false);

    fireEvent.click(confirm);
    await waitFor(() => expect(api).toHaveBeenCalledWith('/user/delete', {
      method: 'DELETE',
      body: JSON.stringify({ password: 'SecurePassword123' })
    }));
  });

  it('applies a role preset without erasing user data and persists the full profile', async () => {
    render(<ProfilePage />);
    fireEvent.click(screen.getByRole('button', { name: /AI \/ Machine Learning Engineer/ }));
    expect((screen.getByPlaceholderText('e.g. Full Stack Engineer | React & Node.js') as HTMLInputElement).value)
      .toBe('Aspiring AI / Machine Learning Engineer');

    fireEvent.click(screen.getByRole('button', { name: 'Save Changes' }));
    await waitFor(() => {
      expect(apiClient.api).toHaveBeenCalledWith('/profile', expect.objectContaining({ method: 'PUT' }));
    });

    const options = vi.mocked(apiClient.api).mock.calls.find(([endpoint]) => endpoint === '/profile')?.[1] as any;
    const saved = JSON.parse(options.body);
    expect(saved.headline).toBe('Aspiring AI / Machine Learning Engineer');
    expect(saved.target_salary).toBe('₹8–10 LPA');
    expect(saved.target_role).toBe('AI / Machine Learning Engineer');
    expect(saved.bio).toBe('Existing professional summary.');
    expect(saved.location).toBe('Coimbatore, India');
    expect(saved.education).toBe('B.Tech AIML');
    expect(saved.experience_years).toBe(0);
    expect(screen.getByText(/Profile updated and saved to database/)).toBeTruthy();
  });
});
