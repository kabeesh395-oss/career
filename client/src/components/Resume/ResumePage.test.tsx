import { beforeEach, afterEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import ResumePage from './ResumePage';
import * as apiClient from '../../api/client';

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
    vi.spyOn(apiClient, 'api').mockImplementation(async (endpoint: string) => {
      if (endpoint === '/resume') return { resumes: [resume], latestAnalysis: null };
      if (endpoint === '/resume/builder') return { resumeText: 'Saved Profile Candidate\\nSKILLS\\nVerified TypeScript' };
      if (endpoint === '/resume/builder/content') return { filename: 'career-hub-profile-resume', text: 'Saved Profile Candidate\\nSKILLS\\nVerified TypeScript' };
      if (endpoint === '/resume/builder') return { resumeText: 'Saved Profile Candidate\\nSKILLS\\nVerified TypeScript' };
      if (endpoint === '/resume/builder/content') return { filename: 'career-hub-profile-resume', text: 'Saved Profile Candidate\\nSKILLS\\nVerified TypeScript' };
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

  it('saves structured work experience and refreshes the profile resume draft', async () => {
    const entries: any[] = [];
    vi.mocked(apiClient.api).mockImplementation(async (endpoint: string, options?: any) => {
      if (endpoint === '/resume') return { resumes: [resume], latestAnalysis: null };
      if (endpoint === '/resume/builder') {
        const experienceText = entries.map(entry => `${entry.job_title} — ${entry.company_name}`).join('\\n');
        return { resumeText: `Saved Profile Candidate\\n${experienceText}`, workExperiences: entries };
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
