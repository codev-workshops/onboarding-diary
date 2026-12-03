export type UserRole = 'EMAIL_VERIFICATION' | 'PENDING' | 'RECRUIT' | 'MANAGER' | 'ADMIN';
export type AccountStatus = 'ACTIVE' | 'DISABLED';

export type TaskStatus = 'DRAFT' | 'TODO' | 'IN_PROGRESS' | 'BLOCKED' | 'COMPLETED';
export type TaskPriority = 'LOW' | 'MEDIUM' | 'HIGH';

export type IssueStatus = 'DRAFT' | 'OPEN' | 'IN_PROGRESS' | 'RESOLVED';
export type IssueSeverity = 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL';

export type FeedbackType = 'POSITIVE' | 'SUGGESTION' | 'CONCERN';
export type FeedbackStatus = 'DRAFT' | 'SUBMITTED' | 'CLOSED';

export type NoteStatus = 'PRIVATE' | 'SHARED_WITH_MANAGER' | 'CLOSED';

export type TotpPolicy = 'NOT_AVAILABLE' | 'OPTIONAL' | 'MANDATORY';

export interface TwoFactorStatus {
  policy: TotpPolicy;
  enrolled: boolean;
  enrolledAt: string | null;
  recoveryCodesRemaining: number;
}

export interface UserProfile {
  id: string;
  email: string;
  name: string;
  role: UserRole;
  accountStatus: AccountStatus;
  departmentId: string | null;
  departmentName: string | null;
  managerId: string | null;
  managerName: string | null;
  startDate: string | null;
  version: number;
  twoFactor?: TwoFactorStatus;
  emailVerificationExpiresAt?: string | null;
}

export interface PageResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  first: boolean;
  last: boolean;
}

export interface ApiFieldError {
  field: string;
  message: string;
}

export interface ApiErrorEnvelope {
  error: {
    code: string;
    message: string;
    details: ApiFieldError[];
    timestamp: string;
    path: string;
  };
}

export const DISPLAY_LABELS: Record<string, string> = {
  DRAFT: 'Draft',
  TODO: 'To Do',
  IN_PROGRESS: 'In Progress',
  BLOCKED: 'Blocked',
  COMPLETED: 'Completed',
  OPEN: 'Open',
  RESOLVED: 'Resolved',
  SUBMITTED: 'Submitted',
  CLOSED: 'Closed',
  PRIVATE: 'Private',
  SHARED_WITH_MANAGER: 'Shared',
  LOW: 'Low',
  MEDIUM: 'Medium',
  HIGH: 'High',
  CRITICAL: 'Critical',
  POSITIVE: 'Positive',
  SUGGESTION: 'Suggestion',
  CONCERN: 'Concern',
  PENDING: 'Pending',
  RECRUIT: 'Recruit',
  MANAGER: 'Manager',
  ADMIN: 'Admin',
  ACTIVE: 'Active',
  DISABLED: 'Disabled',
};

export function displayLabel(code: string): string {
  return DISPLAY_LABELS[code] ?? code;
}
