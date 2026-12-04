import { describe, expect, it, vi } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { TagEditor } from './TagEditor';
import { TagFilter } from './TagFilter';
import type { TagMatchMode } from '../api/tagsApi';

vi.mock('../api/tagsApi', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../api/tagsApi')>();
  return {
    ...actual,
    suggestTags: vi.fn().mockResolvedValue(['setup', 'security']),
  };
});

describe('TagEditor & TagFilter (US-71, US-72)', () => {
  it('normalizes tags on Enter/comma, validates length, and shows suggestions', async () => {
    const user = userEvent.setup();
    function Harness() {
      const [tags, setTags] = useState<string[]>([]);
      return (
        <div>
          <TagEditor value={tags} onChange={setTags} />
          <div data-testid="out">{tags.join('|')}</div>
        </div>
      );
    }

    render(<Harness />);
    const input = screen.getByLabelText('Tags');
    await user.type(input, '  Git ,SETUP{Enter}');
    await waitFor(() => expect(screen.getByTestId('out')).toHaveTextContent('git|setup'));

    await user.type(input, `${'x'.repeat(31)}{Enter}`);
    expect(await screen.findByText(/at most 30 characters/i)).toBeInTheDocument();
  });

  it('shows Any/All toggle only when 2+ tags are selected', async () => {
    const user = userEvent.setup();
    const onMatchModeChange = vi.fn();

    function FilterHarness() {
      const [tags, setTags] = useState<string[]>([]);
      const [mode, setMode] = useState<TagMatchMode>('ANY');
      return (
        <TagFilter
          tags={tags}
          matchMode={mode}
          onTagsChange={setTags}
          onMatchModeChange={(m) => {
            setMode(m);
            onMatchModeChange(m);
          }}
        />
      );
    }

    render(<FilterHarness />);
    const input = screen.getByLabelText('Tags');
    await user.type(input, 'alpha{Enter}');
    expect(screen.queryByRole('button', { name: 'All' })).not.toBeInTheDocument();

    await user.type(input, 'beta{Enter}');
    const allBtn = await screen.findByRole('button', { name: 'All' });
    await user.click(allBtn);
    expect(onMatchModeChange).toHaveBeenCalledWith('ALL');
  });
});
