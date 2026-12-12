import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import EdgeAiPage from './EdgeAiPage';
import * as apiClient from '../../api/client';

describe('AI provider diagnostics journey', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    vi.spyOn(apiClient, 'api').mockResolvedValue({
      activeProvider: {
        providerName: 'Gemini 2.5 Flash',
        type: 'cloud',
        notes: 'Configuration status only; a live generation request has not been verified.'
      },
      dataHandlingNotice: 'Some career features send user-provided text to the configured Gemini cloud service.',
      competitionMetadata: { supportedWorkloads: [] }
    });
  });

  afterEach(() => vi.restoreAllMocks());

  it('retries an unavailable status request and recovers to live provider status', async () => {
    const apiSpy = vi.mocked(apiClient.api);
    apiSpy.mockRejectedValueOnce(new Error('Network unavailable'));

    render(<EdgeAiPage />);
    expect(await screen.findByRole('alert')).toBeTruthy();
    expect(screen.getByText('Network unavailable')).toBeTruthy();

    fireEvent.click(screen.getByRole('button', { name: 'Retry status' }));
    expect(await screen.findByText('Gemini 2.5 Flash')).toBeTruthy();
    expect(apiSpy).toHaveBeenCalledTimes(2);
  });

  it('runs an authenticated server-side Gemini probe and displays the real result', async () => {
    const apiSpy = vi.mocked(apiClient.api);
    apiSpy.mockResolvedValueOnce({
      activeProvider: { providerName: 'Gemini 2.5 Flash', type: 'cloud', notes: 'Configuration only.' },
      competitionMetadata: { supportedWorkloads: [] },
      dataHandlingNotice: 'Cloud AI notice.',
    } as any);
    apiSpy.mockResolvedValueOnce({
      gemini: { configured: true, reachable: true, model: 'gemini-2.5-flash', latencyMs: 412, message: 'Gemini returned a valid connectivity response.' },
    } as any);

    render(<EdgeAiPage />);
    fireEvent.click(await screen.findByRole('button', { name: 'Verify Gemini connection' }));

    expect(await screen.findByText('Gemini connection verified')).toBeTruthy();
    expect(screen.getByText(/gemini-2.5-flash · 412 ms/)).toBeTruthy();
    expect(apiSpy).toHaveBeenNthCalledWith(2, '/edge-ai/verify', { method: 'POST' });
  });
  it('shows configured provider status and measures only browser parsing plus API roundtrip', async () => {
    render(<EdgeAiPage />);
    expect(await screen.findByText('Gemini 2.5 Flash')).toBeTruthy();
    expect(screen.getByText('Not running on NPU hardware')).toBeTruthy();
    expect(screen.getByText(/QNN\/NPU runtime is not implemented or validated/)).toBeTruthy();
    expect(screen.getByText(/a live generation request has not been verified/)).toBeTruthy();
    expect(screen.getByRole('note').textContent).toContain('send user-provided text to the configured Gemini cloud service');

    fireEvent.click(screen.getByRole('button', { name: 'Measure Latency' }));
    await waitFor(() => expect(screen.getByText('API Roundtrip')).toBeTruthy());
    expect(apiClient.api).toHaveBeenCalledTimes(2);
    expect(screen.getByText(/Measures real browser JS tokenization and live HTTP roundtrip/)).toBeTruthy();
  });
});
