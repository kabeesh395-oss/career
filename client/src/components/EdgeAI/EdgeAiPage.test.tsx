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

  it('shows configured provider status and measures only browser parsing plus API roundtrip', async () => {
    render(<EdgeAiPage />);
    expect(await screen.findByText('Gemini 2.5 Flash')).toBeTruthy();
    expect(screen.getByText('Not running on NPU hardware')).toBeTruthy();
    expect(screen.getByText(/a live generation request has not been verified/)).toBeTruthy();
    expect(screen.getByRole('note').textContent).toContain('send user-provided text to the configured Gemini cloud service');

    fireEvent.click(screen.getByRole('button', { name: 'Measure Latency' }));
    await waitFor(() => expect(screen.getByText('API Roundtrip')).toBeTruthy());
    expect(apiClient.api).toHaveBeenCalledTimes(2);
    expect(screen.getByText(/Measures real browser JS tokenization and live HTTP roundtrip/)).toBeTruthy();
  });
});
