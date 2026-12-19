import { afterEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen } from '@testing-library/react';
import AppHeader from './AppHeader';
import * as AuthContextModule from '../../context/AuthContext';

vi.mock('../../context/AuthContext', () => ({ useAuth: vi.fn() }));

describe('AppHeader keyboard navigation', () => {
  afterEach(() => vi.restoreAllMocks());

  it('supports keyboard activation for profile, notifications and command results', () => {
    vi.mocked(AuthContextModule.useAuth).mockReturnValue({
      user: { id: 'header-test-user', fullName: 'Candidate', email: 'candidate@example.test' },
      profile: null,
      refreshProfile: vi.fn()
    } as any);
    const onNavigate = vi.fn();
    render(<AppHeader onNavigate={onNavigate} />);

    const profileShortcut = screen.getByRole('button', { name: 'Open profile for Candidate' });
    fireEvent.keyDown(profileShortcut, { key: 'Enter' });
    expect(onNavigate).toHaveBeenCalledWith('profile');

    const noticesButton = screen.getByRole('button', { name: 'Status Notices' });
    fireEvent.click(noticesButton);
    expect(noticesButton.getAttribute('aria-expanded')).toBe('true');
    expect(screen.getByRole('region', { name: 'Status notifications' })).toBeTruthy();
    fireEvent.keyDown(screen.getByRole('button', { name: 'Open Target Role Not Set' }), { key: ' ' });
    expect(onNavigate).toHaveBeenCalledWith('profile');

    fireEvent.click(screen.getByRole('button', { name: 'Open Quick Search' }));
    expect(screen.getByRole('dialog', { name: 'Quick navigation' })).toBeTruthy();
    fireEvent.keyDown(screen.getByRole('button', { name: 'Open Resume' }), { key: 'Enter' });
    expect(onNavigate).toHaveBeenCalledWith('resume');
  });

  it('exposes the brand home action as a native button', () => {
    vi.mocked(AuthContextModule.useAuth).mockReturnValue({
      user: { id: 'header-test-user', fullName: 'Candidate', email: 'candidate@example.test' },
      profile: null,
      refreshProfile: vi.fn()
    } as any);
    const onNavigate = vi.fn();
    render(<AppHeader onNavigate={onNavigate} />);

    const homeButton = screen.getByRole('button', { name: 'Go to Home' });
    fireEvent.click(homeButton);
    expect(onNavigate).toHaveBeenCalledWith('home');
  });
});
