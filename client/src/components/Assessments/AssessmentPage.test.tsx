import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import AssessmentPage from './AssessmentPage';
import * as apiClient from '../../api/client';
import * as AuthContextModule from '../../context/AuthContext';

vi.mock('../../context/AuthContext', () => ({ useAuth: vi.fn() }));

describe('Career evidence assessment journeys', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    vi.mocked(AuthContextModule.useAuth).mockReturnValue({ user: { id: 'assessment-user-a' } } as any);
    const questions = Array.from({ length: 5 }, (_, index) => ({
      id: `q${index + 1}`,
      prompt: `Question ${index + 1}: choose the supported answer.`,
      options: [`Correct ${index + 1}`, `Incorrect ${index + 1}`]
    }));
    vi.spyOn(apiClient, 'api').mockImplementation(async (endpoint: string) => {
      if (endpoint === '/assessments/aptitude/questions') return { questions };
      if (endpoint === '/assessments/history') return { attempts: [] };
      if (endpoint === '/assessments/aptitude') return { score: 80, evidence: { correct: 4, total: 5 } };
      if (endpoint === '/assessments/communication') return {
        score: 90, evidence: { criteria: [{ id: 'star', label: 'STAR structure', passed: true }] }
      };
      if (endpoint === '/assessments/job-alignment') return {
        score: 75, evidence: { matchedSkills: ['TypeScript'], missingSkills: ['SQL'] }
      };
      return {};
    });
  });

  afterEach(() => vi.restoreAllMocks());

  it('clears prior assessment questions and history when the account changes', async () => {
    let userId = 'assessment-user-a';
    vi.mocked(AuthContextModule.useAuth).mockImplementation(() => ({ user: { id: userId } } as any));
    const api = vi.spyOn(apiClient, 'api').mockImplementation(async (endpoint: string) => {
      if (endpoint === '/assessments/aptitude/questions') return { questions: [{
        id: `question-${userId}`,
        prompt: userId === 'assessment-user-a' ? 'Account A assessment prompt' : 'Account B assessment prompt',
        options: ['A', 'B']
      }] };
      if (endpoint === '/assessments/history') return { attempts: [] };
      return {};
    });

    const view = render(<AssessmentPage />);
    expect(await screen.findByText(/Account A assessment prompt/)).toBeTruthy();
    userId = 'assessment-user-b';
    view.rerender(<AssessmentPage />);
    expect(await screen.findByText(/Account B assessment prompt/)).toBeTruthy();
    expect(screen.queryByText(/Account A assessment prompt/)).toBeNull();
    expect(api).toHaveBeenCalledTimes(4);
  });

  it('does not show an assessment result returned after the account changes', async () => {
    let userId = 'assessment-user-a';
    vi.mocked(AuthContextModule.useAuth).mockImplementation(() => ({ user: { id: userId } } as any));
    let resolveSubmission!: (value: any) => void;
    const submission = new Promise(resolve => { resolveSubmission = resolve; });
    vi.spyOn(apiClient, 'api').mockImplementation(async (endpoint: string) => {
      if (endpoint === '/assessments/aptitude/questions') return { questions: Array.from({ length: 5 }, (_, index) => ({
        id: `q${index + 1}`, prompt: `Question ${index + 1}`, options: ['A', 'B']
      })) };
      if (endpoint === '/assessments/history') return { attempts: [] };
      if (endpoint === '/assessments/aptitude') return submission as any;
      return {};
    });

    const view = render(<AssessmentPage />);
    for (let index = 1; index <= 5; index += 1) {
      fireEvent.click(await screen.findByLabelText('A', { selector: 'input' }).catch(() => screen.getAllByLabelText('A')[index - 1]));
    }
    fireEvent.click(screen.getByRole('button', { name: 'Submit aptitude assessment' }));
    userId = 'assessment-user-b';
    view.rerender(<AssessmentPage />);
    resolveSubmission({ score: 100, evidence: { correct: 5, total: 5 } });
    await waitFor(() => expect(screen.queryByText('Latest result: Aptitude')).toBeNull());
    expect(screen.queryByText('100%')).toBeNull();
  });

  it('submits aptitude, communication and real job-description alignment inputs', async () => {
    render(<AssessmentPage />);

    for (let index = 1; index <= 5; index += 1) {
      fireEvent.click(await screen.findByLabelText(`Correct ${index}`));
    }
    fireEvent.click(screen.getByRole('button', { name: 'Submit aptitude assessment' }));
    await waitFor(() => expect(screen.getByText('80%')).toBeTruthy());
    expect(apiClient.api).toHaveBeenCalledWith('/assessments/aptitude', expect.objectContaining({
      method: 'POST',
      body: JSON.stringify({ answers: { q1: 'Correct 1', q2: 'Correct 2', q3: 'Correct 3', q4: 'Correct 4', q5: 'Correct 5' } })
    }));

    fireEvent.change(screen.getByPlaceholderText(/Situation:/), {
      target: { value: 'Situation: a release failed. Task: restore service. Action: I isolated the issue and added a regression test. Result: deployment became stable.' }
    });
    fireEvent.click(screen.getByRole('button', { name: 'Submit communication practice' }));
    await waitFor(() => expect(screen.getByText('90%')).toBeTruthy());
    expect(apiClient.api).toHaveBeenCalledWith('/assessments/communication', expect.objectContaining({
      method: 'POST',
      body: expect.any(String)
    }));

    fireEvent.change(screen.getByPlaceholderText(/Target role/), { target: { value: 'Junior Backend Developer' } });
    fireEvent.change(screen.getByPlaceholderText(/Paste the job description/), {
      target: { value: 'We need a junior backend developer with TypeScript, SQL, REST APIs, testing, deployment and debugging experience. The role collaborates with product and engineering teams.' }
    });
    fireEvent.click(screen.getByRole('button', { name: 'Analyze job alignment' }));
    await waitFor(() => expect(screen.getByText('75%')).toBeTruthy());
    expect(apiClient.api).toHaveBeenCalledWith('/assessments/job-alignment', expect.objectContaining({
      method: 'POST',
      body: expect.any(String)
    }));
    expect(screen.getByText(/Matched: TypeScript/)).toBeTruthy();
    expect(screen.getByText(/Missing: SQL/)).toBeTruthy();
  });
});
