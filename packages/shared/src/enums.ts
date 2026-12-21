import { z } from 'zod';

export const Role = z.enum(['RECRUIT', 'MANAGER', 'ADMIN']);
export type Role = z.infer<typeof Role>;

export const TaskCategory = z.enum([
  'TRAINING',
  'SETUP',
  'DOCUMENTATION',
  'MEETING',
  'SHADOWING',
  'PROJECT_WORK',
  'OTHER',
]);
export type TaskCategory = z.infer<typeof TaskCategory>;

export const TASK_CATEGORY_LABELS: Record<TaskCategory, string> = {
  TRAINING: 'Training',
  SETUP: 'Setup',
  DOCUMENTATION: 'Documentation',
  MEETING: 'Meeting',
  SHADOWING: 'Shadowing',
  PROJECT_WORK: 'Project Work',
  OTHER: 'Other',
};

export const TaskStatus = z.enum(['TODO', 'IN_PROGRESS', 'DONE']);
export type TaskStatus = z.infer<typeof TaskStatus>;

export const Priority = z.enum(['LOW', 'MEDIUM', 'HIGH']);
export type Priority = z.infer<typeof Priority>;

export const IssueSeverity = z.enum(['LOW', 'MEDIUM', 'HIGH', 'CRITICAL']);
export type IssueSeverity = z.infer<typeof IssueSeverity>;

export const IssueStatus = z.enum(['OPEN', 'IN_PROGRESS', 'RESOLVED']);
export type IssueStatus = z.infer<typeof IssueStatus>;

export const FeedbackType = z.enum(['POSITIVE', 'SUGGESTION', 'CONCERN']);
export type FeedbackType = z.infer<typeof FeedbackType>;

export const ReportType = z.enum(['tasks', 'issues', 'feedback', 'combined']);
export type ReportType = z.infer<typeof ReportType>;

export const ReportFormat = z.enum(['json', 'pdf', 'csv']);
export type ReportFormat = z.infer<typeof ReportFormat>;

export const ROLE_LABELS: Record<Role, string> = {
  RECRUIT: 'Recruit',
  MANAGER: 'Manager',
  ADMIN: 'Admin',
};

export const TASK_STATUS_LABELS: Record<TaskStatus, string> = {
  TODO: 'To do',
  IN_PROGRESS: 'In progress',
  DONE: 'Done',
};

export const PRIORITY_LABELS: Record<Priority, string> = {
  LOW: 'Low',
  MEDIUM: 'Medium',
  HIGH: 'High',
};

export const ISSUE_SEVERITY_LABELS: Record<IssueSeverity, string> = {
  LOW: 'Low',
  MEDIUM: 'Medium',
  HIGH: 'High',
  CRITICAL: 'Critical',
};

export const ISSUE_STATUS_LABELS: Record<IssueStatus, string> = {
  OPEN: 'Open',
  IN_PROGRESS: 'In progress',
  RESOLVED: 'Resolved',
};
