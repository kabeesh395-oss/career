import { beforeEach, afterEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import ResumePage from './ResumePage';
import * as apiClient from '../../api/client';
import * as AuthContextModule from '../../context/AuthContext';

vi.mock('../../context/AuthContext', () => ({ useAuth: vi.fn() }));

describe('Resume export journey', () => {
  const resume = {
    id: 'resume-export-1',
    original_filename: 'candidate-resume.pdf',
    file_size: 1024,
    status: 'analyzed',
    created_at: '2026-12-09T00:00:00.000Z',
  };

  beforeEach(() => {
    vi.restoreAllMocks();
    vi.mocked(AuthContextModule.useAuth).mockReturnValue({ user: { id: 'resume-user-a' }, profile: null } as any);
    vi.spyOn(apiClient, 'api').mockImplementation(async (endpoint: string) => {
      if (endpoint === '/resume') return { resumes: [resume], latestAnalysis: null };
      if (endpoint === '/resume/builder') return { resumeText: 'Saved Profile Candidate\nSKILLS\nVerified TypeScript' };
      if (endpoint === '/resume/builder/content') return { filename: 'career-hub-profile-resume', text: 'Saved Profile Candidate\nSKILLS\nVerified TypeScript' };
      if (endpoint === '/resume/builder') return { resumeText: 'Saved Profile Candidate\nSKILLS\nVerified TypeScript' };
      if (endpoint === '/resume/builder/content') return { filename: 'career-hub-profile-resume', text: 'Saved Profile Candidate\nSKILLS\nVerified TypeScript' };
      if (endpoint === '/resume/resume-export-1/content') {
        return { filename: resume.original_filename, text: 'Candidate Name\nSKILLS\nTypeScript and testing' };
      }
      return {};
    });
    vi.spyOn(apiClient, 'apiBlob').mockResolvedValue(new Blob(['docx-data']));
    Object.defineProperty(URL, 'createObjectURL', { configurable: true, value: vi.fn(() => 'blob:resume-export') });
    Object.defineProperty(URL, 'revokeObjectURL', { configurable: true, value: vi.fn() });
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {});
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('clears uploaded resumes and profile drafts when the authenticated account changes', async () => {
    let userId = 'resume-user-a';
    vi.mocked(AuthContextModule.useAuth).mockImplementation(() => ({ user: { id: userId }, profile: null } as any));
    vi.spyOn(apiClient, 'api').mockImplementation(async (endpoint: string) => {
      if (endpoint === '/resume') return {
        resumes: [{ ...resume, id: `resume-${userId}`, original_filename: userId === 'resume-user-a' ? 'account-a.pdf' : 'account-b.pdf' }],
        latestAnalysis: null
      };
      if (endpoint === '/resume/builder') return { resumeText: userId === 'resume-user-a' ? 'Account A Draft' : 'Account B Draft' };
      return {};
    });

    const view = render(<ResumePage />);
    expect(await screen.findByText('account-a.pdf')).toBeTruthy();
    userId = 'resume-user-b';
    view.rerender(<ResumePage />);
    expect(await screen.findByText('account-b.pdf')).toBeTruthy();
    expect(screen.queryByText('account-a.pdf')).toBeNull();
  });

  it('advertises only resume formats supported by the server parser', async () => {
    render(<ResumePage />);
    await screen.findByText('Upload Candidate Resume');
    const fileInput = document.getElementById('resume-file-input') as HTMLInputElement;
    expect(fileInput.accept).toBe('.pdf,.txt,.docx');
    expect(screen.getByText(/Supports PDF, TXT, and DOCX up to 10MB/)).toBeTruthy();
    expect(screen.queryByText(/Supports PDF, TXT, DOC, and DOCX/)).toBeNull();
  });

  it('downloads a DOCX from the authenticated export endpoint', async () => {
    render(<ResumePage />);
    const download = await screen.findByRole('button', { name: 'Download DOCX' });
    fireEvent.click(download);

    await waitFor(() => {
      expect(apiClient.apiBlob).toHaveBeenCalledWith('/resume/resume-export-1/export?format=docx');
    });
    expect(URL.createObjectURL).toHaveBeenCalled();
    expect(HTMLAnchorElement.prototype.click).toHaveBeenCalled();
  });

  it('exports the profile-driven resume draft as DOCX and print-to-PDF', async () => {
    render(<ResumePage />);
    fireEvent.click(await screen.findByRole('button', { name: 'Download Profile DOCX' }));
    await waitFor(() => {
      expect(apiClient.apiBlob).toHaveBeenCalledWith('/resume/builder/export?format=docx');
    });

    const documentMock = { write: vi.fn(), close: vi.fn(), open: vi.fn() };
    const printWindow = { document: documentMock, print: vi.fn(), onload: null as null | (() => void), close: vi.fn() };
    vi.spyOn(window, 'open').mockReturnValue(printWindow as any);
    fireEvent.click(screen.getByRole('button', { name: 'Print Profile as PDF' }));
    await waitFor(() => {
      expect(apiClient.api).toHaveBeenCalledWith('/resume/builder/content');
      expect(documentMock.write).toHaveBeenCalledWith(expect.stringContaining('Saved Profile Candidate'));
    });
    printWindow.onload?.();
    expect(printWindow.print).toHaveBeenCalled();
  });

  it('does not show a job-match result returned after the account changes', async () => {
    let userId = 'resume-user-a';
    vi.mocked(AuthContextModule.useAuth).mockImplementation(() => ({ user: { id: userId }, profile: null } as any));
    let resolveAnalysis!: (value: any) => void;
    const analysis = new Promise(resolve => { resolveAnalysis = resolve; });
    vi.spyOn(apiClient, 'api').mockImplementation(async (endpoint: string) => {
      if (endpoint === '/resume') return { resumes: [resume], latestAnalysis: null };
      if (endpoint === '/resume/builder') return { resumeText: 'Saved Profile Candidate' };
      if (endpoint === '/resume/analyze-jd') return analysis as any;
      return {};
    });

    const view = render(<ResumePage initialTab="job_description" />);
    fireEvent.change(await screen.findByPlaceholderText(/Paste the job posting requirements/), {
      target: { value: 'Junior backend developer. TypeScript, SQL, REST APIs, tests and debugging.' }
    });
    fireEvent.click(screen.getByRole('button', { name: 'Compare Resume vs Job Description' }));
    userId = 'resume-user-b';
    view.rerender(<ResumePage initialTab="job_description" />);
    resolveAnalysis({ analysis: { overallMatchPercent: 99, jobRoleDetected: 'Stale Account Role' } });

    await waitFor(() => expect(screen.queryByText('99%')).toBeNull());
    expect(screen.queryByText('Stale Account Role')).toBeNull();
  });

  it('compares an uploaded resume with a real pasted job description and labels the result as heuristic', async () => {
    vi.mocked(apiClient.api).mockImplementation(async (endpoint: string) => {
      if (endpoint === '/resume') return { resumes: [resume], latestAnalysis: null };
      if (endpoint === '/resume/builder') return { resumeText: 'Saved Profile Candidate' };
      if (endpoint === '/resume/analyze-jd') return {
        analysis: {
          jobRoleDetected: 'Junior Backend Developer',
          experienceRequirement: 'Entry level',
          overallMatchPercent: 60,
          technicalSkillsRequired: ['TypeScript', 'SQL'],
          matchedSkills: [{ skill: 'TypeScript', evidenceInResume: 'Built TypeScript APIs.' }],
          partialSkills: [],
          missingSkills: [{ skill: 'SQL', importance: 'Required' }],
          softSkillsRequired: []
        }
      };
      return {};
    });

    render(<ResumePage initialTab="job_description" />);
    fireEvent.change(await screen.findByPlaceholderText(/Paste the job posting requirements/), {
      target: { value: 'Junior backend developer. TypeScript, SQL, REST APIs, tests and debugging.' }
    });
    fireEvent.click(screen.getByRole('button', { name: 'Compare Resume vs Job Description' }));

    expect(await screen.findByText('60%')).toBeTruthy();
    expect(screen.getByText('Overall Skill Match (heuristic)')).toBeTruthy();
    expect(screen.getByText(/do not verify proficiency or predict an employer ATS ranking/)).toBeTruthy();
    expect(apiClient.api).toHaveBeenCalledWith('/resume/analyze-jd', expect.objectContaining({
      method: 'POST',
      body: JSON.stringify({
        jobDescription: 'Junior backend developer. TypeScript, SQL, REST APIs, tests and debugging.',
        resumeId: resume.id
      })
    }));
  });

  it('saves structured work experience and refreshes the profile resume draft', async () => {
    const entries: any[] = [];
    vi.mocked(apiClient.api).mockImplementation(async (endpoint: string, options?: any) => {
      if (endpoint === '/resume') return { resumes: [resume], latestAnalysis: null };
      if (endpoint === '/resume/builder') {
        const experienceText = entries.map(entry => `${entry.job_title} — ${entry.company_name}`).join('\n');
        return { resumeText: `Saved Profile Candidate\n${experienceText}`, workExperiences: entries };
      }
      if (endpoint === '/profile/work-experience' && options?.method === 'POST') {
        const body = JSON.parse(options.body);
        const entry = {
          id: 'work-entry-1', company_name: body.companyName, job_title: body.jobTitle,
          employment_type: body.employmentType, location: body.location,
          start_date: body.startDate, end_date: body.endDate, is_current: body.isCurrent ? 1 : 0,
          description: body.description
        };
        entries.push(entry);
        return { workExperience: entry };
      }
      return {};
    });

    render(<ResumePage />);
    fireEvent.change(await screen.findByLabelText('Company'), { target: { value: 'Example Labs' } });
    fireEvent.change(screen.getByLabelText('Job title'), { target: { value: 'Software Intern' } });
    fireEvent.change(screen.getByLabelText('Start month'), { target: { value: '2024-01' } });
    fireEvent.change(screen.getByLabelText('End month'), { target: { value: '2024-06' } });
    fireEvent.change(screen.getByLabelText('Responsibilities and achievements'), { target: { value: 'Built API tests.' } });
    fireEvent.click(screen.getByRole('button', { name: 'Add experience' }));

    await waitFor(() => {
      expect(apiClient.api).toHaveBeenCalledWith('/profile/work-experience', expect.objectContaining({ method: 'POST' }));
      expect(screen.getByText('Software Intern · Example Labs')).toBeTruthy();
    });
    expect(entries).toHaveLength(1);
  });

  it('opens a Unicode-capable print view and requests the owner-scoped resume text for PDF saving', async () => {
    const documentMock = {
      write: vi.fn(),
      close: vi.fn(),
      open: vi.fn(),
    };
    const printWindow = {
      document: documentMock,
      print: vi.fn(),
      onload: null as null | (() => void),
      close: vi.fn(),
    };
    vi.spyOn(window, 'open').mockReturnValue(printWindow as any);

    render(<ResumePage />);
    fireEvent.click(await screen.findByRole('button', { name: 'Print / Save PDF' }));

    await waitFor(() => {
      expect(apiClient.api).toHaveBeenCalledWith('/resume/resume-export-1/content');
      expect(documentMock.write).toHaveBeenCalledWith(expect.stringContaining('Candidate Name'));
    });
    expect(documentMock.write).toHaveBeenCalledWith(expect.stringContaining('@page { size: A4'));
    printWindow.onload?.();
    expect(printWindow.print).toHaveBeenCalled();
  });
});
