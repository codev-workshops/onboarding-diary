import { describe, expect, it } from 'vitest';
import { render, screen } from '@testing-library/react';
import { BreakdownPieChart, percentOf } from './BreakdownPieChart';

const slices = [
  { key: 'HIGH', label: 'High', count: 3, color: '#d32f2f' },
  { key: 'MEDIUM', label: 'Medium', count: 0, color: '#ed6c02' },
  { key: 'LOW', label: 'Low', count: 1, color: '#bdbdbd' },
];

describe('BreakdownPieChart', () => {
  it('lists every category in order with counts, including zero, and a total', () => {
    render(<BreakdownPieChart title="Tasks by Priority" slices={slices} emptyText="No tasks" />);

    const items = screen.getAllByRole('listitem').map((li) => li.textContent);
    expect(items).toEqual(['High3', 'Medium0', 'Low1']);
    expect(screen.getByLabelText('Tasks by Priority Medium')).toHaveTextContent('0');
    expect(screen.getByText('Total 4')).toBeInTheDocument();
    expect(screen.getByRole('group', { name: 'Tasks by Priority: High 3, Medium 0, Low 1' })).toBeInTheDocument();
    expect(screen.queryByText('No tasks')).not.toBeInTheDocument();
  });

  it('shows the empty-state text instead of a chart when every count is zero', () => {
    const empty = slices.map((s) => ({ ...s, count: 0 }));
    const { container } = render(
      <BreakdownPieChart title="Open Issues by Severity" slices={empty} emptyText="No open issues" />
    );

    expect(screen.getByText('No open issues')).toBeInTheDocument();
    expect(container.querySelector('svg')).toBeNull();
    expect(screen.queryByText(/^Total/)).not.toBeInTheDocument();
    expect(screen.getAllByRole('listitem')).toHaveLength(3);
  });

  it('computes rounded percentages and guards against a zero total', () => {
    expect(percentOf(1, 3)).toBe(33);
    expect(percentOf(2, 3)).toBe(67);
    expect(percentOf(4, 4)).toBe(100);
    expect(percentOf(0, 0)).toBe(0);
  });
});
