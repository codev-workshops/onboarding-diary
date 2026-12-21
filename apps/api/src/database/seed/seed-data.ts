import type {
  FeedbackType,
  IssueSeverity,
  IssueStatus,
  Priority,
  Role,
  TaskCategory,
  TaskStatus,
} from '@onboarding-diary/shared';

const DAY_MS = 24 * 60 * 60 * 1000;

export function utcToday(now: Date = new Date()): Date {
  return new Date(Date.UTC(now.getUTCFullYear(), now.getUTCMonth(), now.getUTCDate()));
}

export function daysBefore(date: Date, days: number): Date {
  return new Date(date.getTime() - days * DAY_MS);
}

export interface SeedUser {
  key: 'admin' | 'manager' | 'recruit';
  email: string;
  name: string;
  role: Role;
  department: string;
  startDate: Date;
}

export interface SeedTask {
  date: Date;
  title: string;
  description: string;
  category: TaskCategory;
  status: TaskStatus;
  priority: Priority;
}

export interface SeedIssue {
  date: Date;
  title: string;
  description: string;
  severity: IssueSeverity;
  status: IssueStatus;
  resolutionNotes: string | null;
  resolvedAt: Date | null;
}

export interface SeedFeedback {
  date: Date;
  subject: string;
  type: FeedbackType;
  details: string;
}

export interface SeedNote {
  date: Date;
  title: string;
  content: string;
  tags: string[];
}

export interface SeedData {
  users: SeedUser[];
  recruitEntries: {
    tasks: SeedTask[];
    issues: SeedIssue[];
    feedback: SeedFeedback[];
    notes: SeedNote[];
  };
}

type TaskRow = [daysAgo: number, string, string, TaskCategory, TaskStatus, Priority];
type IssueRow = [daysAgo: number, string, string, IssueSeverity, IssueStatus, string | null];
type FeedbackRow = [daysAgo: number, string, FeedbackType, string];
type NoteRow = [daysAgo: number, string, string, string[]];

const TASKS: TaskRow[] = [
  [
    29,
    'Set up laptop and VPN',
    'Imaged the laptop, enrolled in MDM and configured the corporate VPN client.',
    'SETUP',
    'DONE',
    'HIGH',
  ],
  [
    29,
    'Complete HR onboarding paperwork',
    'Signed the employment documents and submitted bank and tax details.',
    'OTHER',
    'DONE',
    'MEDIUM',
  ],
  [
    28,
    'Complete security awareness training',
    'Finished the phishing, data handling and password policy modules.',
    'TRAINING',
    'DONE',
    'HIGH',
  ],
  [
    28,
    'Welcome lunch with the team',
    'Met the Payments squad and learned who owns which services.',
    'MEETING',
    'DONE',
    'LOW',
  ],
  [
    27,
    'Request access to GitHub, Jira and Slack',
    'Raised access requests through the IT portal; all approved within a day.',
    'SETUP',
    'DONE',
    'HIGH',
  ],
  [
    26,
    'Read the engineering handbook',
    'Covered coding standards, branching strategy and the incident process.',
    'DOCUMENTATION',
    'DONE',
    'MEDIUM',
  ],
  [
    25,
    'Agree 30/60/90 day plan with manager',
    'First 1:1 with Maya to set goals for the first three months.',
    'MEETING',
    'DONE',
    'HIGH',
  ],
  [
    23,
    'Set up local development environment',
    'Cloned the monorepo, installed toolchains and ran the payments service locally.',
    'SETUP',
    'DONE',
    'HIGH',
  ],
  [
    21,
    'Shadow a code review session',
    'Watched two senior engineers review a schema migration PR.',
    'SHADOWING',
    'DONE',
    'MEDIUM',
  ],
  [
    19,
    'Complete Git workflow training',
    'Practised rebasing, interactive staging and resolving merge conflicts.',
    'TRAINING',
    'DONE',
    'MEDIUM',
  ],
  [
    17,
    'Document local setup gotchas',
    'Added a troubleshooting section to the team wiki for new joiners.',
    'DOCUMENTATION',
    'DONE',
    'LOW',
  ],
  [
    15,
    'Attend sprint planning',
    'Joined my first sprint planning and picked up two small tickets.',
    'MEETING',
    'DONE',
    'MEDIUM',
  ],
  [
    12,
    'Shadow the on-call engineer',
    'Following the on-call rotation for a week to learn alert triage.',
    'SHADOWING',
    'IN_PROGRESS',
    'MEDIUM',
  ],
  [
    10,
    'Cloud platform fundamentals course',
    'Working through the internal course on our AWS account structure.',
    'TRAINING',
    'IN_PROGRESS',
    'MEDIUM',
  ],
  [
    8,
    'Pair on payments retry bug',
    'Pairing with Kasun on duplicate retries when the gateway times out.',
    'PROJECT_WORK',
    'IN_PROGRESS',
    'HIGH',
  ],
  [
    6,
    'Update service runbook diagrams',
    'Redrawing the payments sequence diagrams to match the current flow.',
    'DOCUMENTATION',
    'IN_PROGRESS',
    'LOW',
  ],
  [
    4,
    'Fix first good-first-issue bug',
    'Currency formatting is wrong for LKR amounts on the receipts page.',
    'PROJECT_WORK',
    'TODO',
    'MEDIUM',
  ],
  [
    3,
    'Write unit tests for date utilities',
    'Cover timezone edge cases in the settlement date helpers.',
    'PROJECT_WORK',
    'TODO',
    'LOW',
  ],
  [
    2,
    'Prepare show-and-tell demo',
    'Five-minute demo of the receipts fix for Friday show-and-tell.',
    'MEETING',
    'TODO',
    'HIGH',
  ],
  [
    1,
    'Review observability dashboards',
    'Learn which Grafana dashboards the team checks during incidents.',
    'OTHER',
    'TODO',
    'LOW',
  ],
];

const ISSUES: IssueRow[] = [
  [
    27,
    'No access to staging database',
    'Staging DB connections are rejected with "permission denied for schema payments".',
    'HIGH',
    'RESOLVED',
    'Platform team added me to the staging-readonly group; access confirmed the next morning.',
  ],
  [
    24,
    'VPN disconnects every hour',
    'The VPN client drops the connection roughly every 60 minutes and needs a manual reconnect.',
    'MEDIUM',
    'RESOLVED',
    'IT pushed an updated VPN profile with a longer session timeout.',
  ],
  [
    20,
    'CI blocked by expired test certificate',
    'All pipeline runs fail at the integration stage because the mock gateway certificate expired.',
    'CRITICAL',
    'RESOLVED',
    'DevOps rotated the certificate and added an expiry alert 30 days ahead.',
  ],
  [
    14,
    'Outdated README build steps',
    'The README still references Node 18 and a removed bootstrap script.',
    'LOW',
    'OPEN',
    null,
  ],
  [
    9,
    'Flaky payments integration tests',
    'Two integration tests fail intermittently on CI because of shared fixture state.',
    'MEDIUM',
    'IN_PROGRESS',
    null,
  ],
  [
    5,
    'No test data in local payments sandbox',
    'The local sandbox has no merchant fixtures, so checkout flows cannot be tested end to end.',
    'HIGH',
    'OPEN',
    null,
  ],
];

const FEEDBACK: FeedbackRow[] = [
  [
    26,
    'Buddy system was very helpful',
    'POSITIVE',
    'Having a buddy to ask "silly" questions made the first week much less stressful.',
  ],
  [
    22,
    'Add a glossary of internal acronyms',
    'SUGGESTION',
    'Meetings use many acronyms (PSP, MID, SLO burn). A shared glossary would help new joiners.',
  ],
  [
    18,
    'Too many meetings in week one',
    'CONCERN',
    'Week one had over 20 hours of meetings, leaving little time for setup and hands-on learning.',
  ],
  [
    11,
    'Clear first-week checklist',
    'POSITIVE',
    'The onboarding checklist made it obvious what to do each day and who to contact.',
  ],
  [
    4,
    'Record architecture walkthroughs',
    'SUGGESTION',
    'Recording the architecture sessions would let new joiners rewatch them while exploring the code.',
  ],
];

const NOTES: NoteRow[] = [
  [
    28,
    'Team structure and who to ask',
    '- **Maya** – manager, priorities and career\n- **Kasun** – payments domain expert\n- **Dilini** – platform and CI questions',
    ['team'],
  ],
  [
    25,
    'Payments service architecture',
    'API gateway → payments service → PSP adapters. Events go to Kafka and settlement runs as a nightly batch.',
    ['architecture'],
  ],
  [
    23,
    'Local dev setup tips',
    'Run `make bootstrap` before the first build, and use the `dev` AWS profile for local secrets.',
    ['tooling', 'til'],
  ],
  [
    20,
    'Deployment pipeline stages',
    'Build → unit tests → integration tests → staging deploy → smoke tests → manual production approval.',
    ['architecture', 'tooling'],
  ],
  [
    16,
    'TIL: feature flags',
    'New features ship behind flags; flags must be removed within two sprints of full rollout.',
    ['til'],
  ],
  [
    13,
    'Code review etiquette',
    'Prefix nits with "nit:", approve with comments when only nits remain, and aim to review within one working day.',
    ['team', 'til'],
  ],
  [
    7,
    'Useful CLI aliases',
    '`gco` checkout, `gpr` open a PR in the browser, `k` for kubectl in the staging context.',
    ['tooling'],
  ],
  [
    2,
    'Questions for next 1:1',
    '1. When can I join the on-call rotation?\n2. Which conference budget applies to new joiners?',
    ['team'],
  ],
];

export function buildSeedData(today: Date = utcToday()): SeedData {
  const at = (daysAgo: number) => daysBefore(today, daysAgo);
  const resolvedAt = (daysAgo: number) =>
    new Date(at(Math.max(daysAgo - 1, 0)).getTime() + 10 * 60 * 60 * 1000);

  return {
    users: [
      {
        key: 'admin',
        email: 'admin@onboarding.local',
        name: 'Admin User',
        role: 'ADMIN',
        department: 'People Ops',
        startDate: new Date('2024-01-15T00:00:00Z'),
      },
      {
        key: 'manager',
        email: 'manager@onboarding.local',
        name: 'Maya Perera',
        role: 'MANAGER',
        department: 'Engineering',
        startDate: new Date('2023-06-01T00:00:00Z'),
      },
      {
        key: 'recruit',
        email: 'recruit@onboarding.local',
        name: 'Nimal Silva',
        role: 'RECRUIT',
        department: 'Engineering',
        startDate: at(30),
      },
    ],
    recruitEntries: {
      tasks: TASKS.map(([daysAgo, title, description, category, status, priority]) => ({
        date: at(daysAgo),
        title,
        description,
        category,
        status,
        priority,
      })),
      issues: ISSUES.map(([daysAgo, title, description, severity, status, resolutionNotes]) => ({
        date: at(daysAgo),
        title,
        description,
        severity,
        status,
        resolutionNotes,
        resolvedAt: status === 'RESOLVED' ? resolvedAt(daysAgo) : null,
      })),
      feedback: FEEDBACK.map(([daysAgo, subject, type, details]) => ({
        date: at(daysAgo),
        subject,
        type,
        details,
      })),
      notes: NOTES.map(([daysAgo, title, content, tags]) => ({
        date: at(daysAgo),
        title,
        content,
        tags,
      })),
    },
  };
}
