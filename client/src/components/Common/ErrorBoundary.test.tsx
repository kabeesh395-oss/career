import React from 'react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import ErrorBoundary from './ErrorBoundary';

function BrokenScreen(): never {
  throw new Error('render failure');
}

describe('Application error boundary', () => {
  afterEach(() => vi.restoreAllMocks());

  it('contains render failures and provides a reload recovery action', () => {
    vi.spyOn(console, 'error').mockImplementation(() => undefined);
    render(
      <ErrorBoundary>
        <BrokenScreen />
      </ErrorBoundary>
    );

    expect(screen.getByRole('alert')).toBeTruthy();
    expect(screen.getByText('Career Hub could not render this screen')).toBeTruthy();
    expect(screen.getByRole('button', { name: 'Reload Career Hub' })).toBeTruthy();
  });
});
