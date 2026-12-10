import { afterEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen } from '@testing-library/react';
import AppHeader from './AppHeader';
import * as AuthContextModule from '../../context/AuthContext';

vi.mock('../../context/AuthContext', () => ({ useAuth: vi.fn() }));

describe('AppHeader keyboard navigation', () => {
  afterEach(() => vi.restoreAllMocks());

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
