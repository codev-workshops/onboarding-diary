import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { IssueEntry, TaskEntry } from '../api/types'
import { today } from '../components/useForm'
import { isOverdue, issuesConfig, tasksConfig } from '../pages/entryConfigs'

const shift = (days: number) => {
  const d = new Date()
  d.setDate(d.getDate() + days)
  return d.toLocaleDateString('en-CA')
}

const task = (over: Partial<TaskEntry>): TaskEntry => ({
  id: 1, userId: 1, date: shift(-3), title: 'T', description: null, category: 'Setup', status: 'InProgress',
  priority: 'Medium', dueDate: null, createdAt: '', updatedAt: '', ...over,
})

const dueColumn = tasksConfig.columns!.find((c) => c.header === 'Due')!

describe('task due date', () => {
  it('is overdue only when past due and not completed', () => {
    expect(isOverdue(task({ dueDate: shift(-1) }))).toBe(true)
    expect(isOverdue(task({ dueDate: shift(-1), status: 'Completed' }))).toBe(false)
    expect(isOverdue(task({ dueDate: today() }))).toBe(false)
    expect(isOverdue(task({ dueDate: null }))).toBe(false)
  })

  it('highlights overdue tasks in the list', () => {
    render(<>{dueColumn.render(task({ dueDate: shift(-1) }))}</>)
    expect(screen.getByText('Overdue')).toBeInTheDocument()
  })

  it('shows a dash when there is no due date', () => {
    render(<>{dueColumn.render(task({}))}</>)
    expect(screen.getByText('—')).toBeInTheDocument()
    expect(screen.queryByText('Overdue')).not.toBeInTheDocument()
  })

  it('rejects a due date before the task date', () => {
    const field = tasksConfig.fields.find((f) => f.name === 'dueDate')!
    expect(field.validate!('2026-01-01', { date: '2026-01-02' })).toBeTruthy()
    expect(field.validate!('2026-01-02', { date: '2026-01-02' })).toBeUndefined()
    expect(field.validate!('', { date: '2026-01-02' })).toBeUndefined()
  })

  it('sends the local date with the due filter', () => {
    expect(tasksConfig.extraQuery!({ due: 'Overdue' })).toEqual({ today: today() })
    expect(tasksConfig.extraQuery!({})).toEqual({ today: null })
  })

  it('round-trips the due date through the form', () => {
    expect(tasksConfig.toValues(task({ dueDate: '2026-12-31' })).dueDate).toBe('2026-12-31')
    expect(tasksConfig.emptyValues().dueDate).toBe('')
  })
})

describe('issue priority', () => {
  const issue: IssueEntry = {
    id: 1, userId: 1, date: today(), title: 'I', description: 'd', severity: 'Low', status: 'Open',
    priority: 'P1', resolutionNotes: null, createdAt: '', updatedAt: '',
  }

  it('offers four priorities, defaults to P3 and can be filtered', () => {
    expect(issuesConfig.fields.find((f) => f.name === 'priority')!.options).toEqual(['P1', 'P2', 'P3', 'P4'])
    expect(issuesConfig.emptyValues().priority).toBe('P3')
    expect(issuesConfig.filters.map((f) => f.name)).toContain('priority')
  })

  it('shows the priority in the list', () => {
    render(<>{issuesConfig.columns!.find((c) => c.header === 'Priority')!.render(issue)}</>)
    expect(screen.getByText('P1')).toBeInTheDocument()
  })
})
