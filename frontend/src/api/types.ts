export type Role = 'Recruit' | 'Manager' | 'Admin'

export const TASK_CATEGORIES = ['Training', 'Setup', 'Meeting', 'Documentation', 'Development', 'Other'] as const
export const TASK_STATUSES = ['NotStarted', 'InProgress', 'Completed', 'Blocked'] as const
export const PRIORITIES = ['Low', 'Medium', 'High'] as const
export const ISSUE_SEVERITIES = ['Low', 'Medium', 'High', 'Critical'] as const
export const ISSUE_PRIORITIES = ['P1', 'P2', 'P3', 'P4'] as const
export const TASK_DUE = ['Overdue', 'Today', 'Next7Days', 'NoDueDate'] as const
export const ISSUE_STATUSES = ['Open', 'InProgress', 'Resolved', 'Closed'] as const
export const FEEDBACK_TYPES = ['Positive', 'Suggestion', 'Concern'] as const
export const ROLES: readonly Role[] = ['Recruit', 'Manager', 'Admin']

export interface User {
  id: number
  email: string
  fullName: string
  role: Role
  department: string
  startDate: string
  managerId: number | null
  managerName: string | null
  isActive: boolean
}

export interface AuthResponse {
  token: string
  expiresAt: string
  user: User
}

interface EntryBase {
  id: number
  userId: number
  date: string
  createdAt: string
  updatedAt: string
}

export interface TaskEntry extends EntryBase {
  title: string
  description: string | null
  category: string
  status: string
  priority: string
  dueDate: string | null
}

export interface IssueEntry extends EntryBase {
  title: string
  description: string
  severity: string
  status: string
  priority: string
  resolutionNotes: string | null
}

export interface FeedbackEntry extends EntryBase {
  subject: string
  type: string
  details: string
}

export interface NoteEntry extends EntryBase {
  title: string
  content: string
  tags: string[]
}

export interface Dashboard {
  recruit: { id: number; fullName: string }
  tasks: { total: number; byStatus: Record<string, number> }
  taskCompletionPercent: number
  issues: { total: number; open: number; bySeverity: Record<string, number> }
  feedbackCount: number
  notesCount: number
  openIssues: { id: number; date: string; title: string; severity: string; status: string }[]
  recentEntries: { kind: string; id: number; date: string; title: string; status: string | null; createdAt: string }[]
}

/** Splits PascalCase enum values for display: "InProgress" -> "In progress". */
export const label = (value: string) =>
  value.replace(/([a-z])([A-Z])/g, '$1 $2').replace(/ (\w)/g, (_, c: string) => ` ${c.toLowerCase()}`)
