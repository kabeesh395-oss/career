import { afterEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen } from '@testing-library/react';
import Sidebar from './Sidebar';
import * as AuthContextModule from '../../context/AuthContext';

vi.mock('../../context/AuthContext', () => ({ useAuth: vi.fn() }));
vi.mock('../Common/CareerHubLogo', () => ({
  CareerHubLogo: () => <span>Career Hub</span>
}));

describe('Sidebar keyboard-accessible navigation', () => {
  afterEach(() => vi.restoreAllMocks());

  it('exposes the brand home action as a button and navigates to Home', () => {
    vi.mocked(AuthContextModule.useAuth).mockReturnValue({
      user: { fullName: 'Candidate', email: 'candidate@example.test' },
      logout: vi.fn()
    } as any);
    const onNavigate = vi.fn();
    render(<Sidebar activePage="profile" onNavigate={onNavigate} />);

    const homeBrand = screen.getByRole('button', { name: 'Go to Home' });
    expect(homeBrand).toBeTruthy();
    fireEvent.click(homeBrand);
    expect(onNavigate).toHaveBeenCalledWith('home');

    fireEvent.click(screen.getByRole('menuitem', { name: 'Skills' }));
    expect(onNavigate).toHaveBeenCalledWith('skills');
  });

  it('closes the mobile drawer after a navigation choice', () => {
    vi.mocked(AuthContextModule.useAuth).mockReturnValue({
      user: { fullName: 'Candidate', email: 'candidate@example.test' },
      logout: vi.fn()
    } as any);
    const onNavigate = vi.fn();
    const onCloseMobile = vi.fn();
    render(<Sidebar activePage="home" onNavigate={onNavigate} isOpenMobile onCloseMobile={onCloseMobile} />);

    fireEvent.click(screen.getByRole('menuitem', { name: 'Resume' }));
    expect(onNavigate).toHaveBeenCalledWith('resume');
    expect(onCloseMobile).toHaveBeenCalled();
  });
});
