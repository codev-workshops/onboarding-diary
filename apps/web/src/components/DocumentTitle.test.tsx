import { render } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { DocumentTitle } from './DocumentTitle';

describe('DocumentTitle', () => {
  it('restores the outer title when a nested title unmounts', () => {
    const { rerender } = render(
      <>
        <DocumentTitle title="Nimal Silva" />
        <DocumentTitle title="Set up laptop" />
      </>,
    );
    expect(document.title).toBe('Set up laptop · Onboarding Diary');

    rerender(<DocumentTitle title="Nimal Silva" />);
    expect(document.title).toBe('Nimal Silva · Onboarding Diary');
  });
});
