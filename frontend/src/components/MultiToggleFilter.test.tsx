import { describe, expect, it, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { MultiToggleFilter } from './MultiToggleFilter';

type Status = 'PENDING' | 'ACTIVE';

function Harness({ onChange }: { onChange: (next: Status[]) => void }) {
  const [selected, setSelected] = useState<Status[]>([]);
  return (
    <MultiToggleFilter<Status>
      label="Status"
      options={[
        { value: 'PENDING', label: 'Pending' },
        { value: 'ACTIVE', label: 'Active' },
      ]}
      selected={selected}
      onChange={(next) => {
        setSelected(next);
        onChange(next);
      }}
    />
  );
}

describe('MultiToggleFilter', () => {
  it('exposes the selected state of each pill via aria-pressed', async () => {
    const user = userEvent.setup();
    const onChange = vi.fn();
    render(<Harness onChange={onChange} />);

    expect(screen.getByRole('group', { name: 'Status filter' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'All', pressed: true })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Pending', pressed: false })).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Pending' }));
    await user.click(screen.getByRole('button', { name: 'Active' }));
    expect(onChange).toHaveBeenLastCalledWith(['PENDING', 'ACTIVE']);
    expect(screen.getByRole('button', { name: 'All', pressed: false })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Pending', pressed: true })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Active', pressed: true })).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Pending' }));
    expect(screen.getByRole('button', { name: 'Pending', pressed: false })).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'All' }));
    expect(onChange).toHaveBeenLastCalledWith([]);
    expect(screen.getByRole('button', { name: 'All', pressed: true })).toBeInTheDocument();
  });
});
