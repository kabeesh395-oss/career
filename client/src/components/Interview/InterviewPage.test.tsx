import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import InterviewPage from './InterviewPage';
import * as apiClient from '../../api/client';
import * as AuthContextModule from '../../context/AuthContext';

vi.mock('../../context/AuthContext', () => ({ useAuth: vi.fn() }));

describe('Mock interview journey', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    vi.mocked(AuthContextModule.useAuth).mockReturnValue({ user: { id: 'interview-user-a' }, profile: { target_role: 'Data Scientist' } } as any);
    let submitted = 0;
    const questions = [
      { id: 'question-1', question_text: 'Explain a data pipeline.', category: 'Technical', difficulty: 'expert' },
      { id: 'question-2', question_text: 'How do you monitor model drift?', category: 'ML Operations', difficulty: 'expert' }
    ];
    vi.spyOn(apiClient, 'api').mockImplementation(async (endpoint: string, options?: any) => {
      if (endpoint === '/interview/history') return { interviews: [] };
      if (endpoint === '/interview/start') return {
        interview: { id: 'interview-1', role_target: 'Data Scientist', difficulty: 'expert', status: 'in_progress', total_questions: 2, completed_questions: 0 },
        questions
      };
      if (endpoint === '/interview/interview-1/answer' && options?.method === 'POST') {
        submitted += 1;
        const questionId = JSON.parse(options.body).questionId;
        const answer = {
          id: `answer-${submitted}`, question_id: questionId, score: submitted === 1 ? 82 : 88,
          feedback: `Evidence-based feedback ${submitted}`, suggested_improvement: 'Add a measurable example.'
        };
        return {
          answer,
          interview: {
            id: 'interview-1', role_target: 'Data Scientist', difficulty: 'expert',
            status: submitted === 2 ? 'completed' : 'in_progress',
            total_questions: 2, completed_questions: submitted, overall_score: 85
          },
          evaluation: { score: answer.score, feedback: answer.feedback, suggestedImprovement: answer.suggested_improvement }
        };
      }
      return {};
    });
  });

  afterEach(() => vi.restoreAllMocks());

  it('clears prior interview history when the authenticated account changes', async () => {
    let userId = 'interview-user-a';
    vi.mocked(AuthContextModule.useAuth).mockImplementation(() => ({ user: { id: userId }, profile: { target_role: 'Data Scientist' } } as any));
    const api = vi.spyOn(apiClient, 'api').mockImplementation(async (endpoint: string) => {
      if (endpoint === '/interview/history') return { interviews: [{
        id: `interview-${userId}`,
        role_target: userId === 'interview-user-a' ? 'Account A Role' : 'Account B Role',
        status: 'completed',
        created_at: '2026-12-10T00:00:00.000Z',
        completed_questions: 1,
        total_questions: 1
      }] };
      return {};
    });

    const view = render(<InterviewPage />);
    expect(await screen.findByText('Account A Role')).toBeTruthy();
    userId = 'interview-user-b';
    view.rerender(<InterviewPage />);
    expect(await screen.findByText('Account B Role')).toBeTruthy();
    expect(screen.queryByText('Account A Role')).toBeNull();
    expect(api).toHaveBeenCalledTimes(2);
  });

  it('does not open a session returned after the authenticated account changes', async () => {
    let userId = 'interview-user-a';
    vi.mocked(AuthContextModule.useAuth).mockImplementation(() => ({ user: { id: userId }, profile: { target_role: 'Data Scientist' } } as any));
    let resolveStart!: (value: any) => void;
    const start = new Promise(resolve => { resolveStart = resolve; });
    vi.spyOn(apiClient, 'api').mockImplementation(async (endpoint: string) => {
      if (endpoint === '/interview/history') return { interviews: [] };
      if (endpoint === '/interview/start') return start as any;
      return {};
    });

    const view = render(<InterviewPage />);
    fireEvent.click(await screen.findByRole('button', { name: 'Start Interview' }));
    userId = 'interview-user-b';
    view.rerender(<InterviewPage />);
    resolveStart({
      interview: { id: 'stale-interview', role_target: 'Data Scientist', difficulty: 'expert', status: 'in_progress' },
      questions: [{ id: 'stale-question', question_text: 'Stale account question', category: 'Technical', difficulty: 'expert' }]
    });

    await waitFor(() => expect(screen.queryByText('Stale account question')).toBeNull());
    expect(screen.queryByText('Mock Interview: Data Scientist')).toBeNull();
    expect(screen.getByRole('button', { name: 'Start Interview' })).toBeTruthy();
  });

  it('starts the selected role/difficulty, submits answers and displays evaluation results', async () => {
    render(<InterviewPage />);
    fireEvent.change(await screen.findByLabelText('Interview Difficulty'), { target: { value: 'expert' } });
    fireEvent.click(screen.getByRole('button', { name: 'Start Interview' }));

    expect(await screen.findByText('Explain a data pipeline.')).toBeTruthy();
    expect(screen.getByText(/does not evaluate correctness, clarity, or job readiness/)).toBeTruthy();
    expect(apiClient.api).toHaveBeenCalledWith('/interview/start', expect.objectContaining({
      method: 'POST',
      body: JSON.stringify({ difficulty: 'expert', targetRole: 'Data Scientist' })
    }));

    fireEvent.change(screen.getByPlaceholderText(/Write a structured response/), { target: { value: 'I would validate data quality and monitor latency.' } });
    fireEvent.click(screen.getByRole('button', { name: 'Submit answer' }));
    expect(await screen.findByText('How do you monitor model drift?')).toBeTruthy();
    expect(screen.getByText(/Previous Answer Practice Indicator: 82\/100/)).toBeTruthy();

    fireEvent.change(screen.getByPlaceholderText(/Write a structured response/), { target: { value: 'I monitor drift using PSI and scheduled validation.' } });
    fireEvent.click(screen.getByRole('button', { name: 'Submit answer' }));

    await waitFor(() => expect(screen.getByText('85%')).toBeTruthy());
    expect(screen.getByText(/Evidence-based feedback 1/)).toBeTruthy();
    expect(screen.getByText(/Evidence-based feedback 2/)).toBeTruthy();
  });
});
