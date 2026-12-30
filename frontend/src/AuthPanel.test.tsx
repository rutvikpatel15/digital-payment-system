// @vitest-environment jsdom
import { describe, expect, it } from 'vitest';
import { fireEvent, render, screen } from '@testing-library/react';
import { AuthPanel } from './AuthPanel';

describe('authentication form', () => {
  it('rejects an empty registration form before calling the API', () => {
    render(<AuthPanel />);
    fireEvent.click(screen.getByRole('button', { name: 'Register' }));
    fireEvent.click(screen.getByRole('button', { name: 'Register' }));
    expect(screen.getByRole('alert').textContent).toContain('valid email');
  });
});
