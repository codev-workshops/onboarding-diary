-- Indexes for the E1 search / E2 analytics / dashboard query shapes (see README "Performance").

-- Analytics "tasks completed per period" and dashboard completed-this-week counts: recruit + status + date range.
CREATE INDEX ix_tasks_recruit_status_date ON tasks (recruit_id, status, task_date);
DROP INDEX IF EXISTS ix_tasks_recruit_status;

-- Admin (all-recruit) analytics scans by date and the admin dashboard "entries in the last 7 days" counts.
CREATE INDEX ix_tasks_date ON tasks (task_date);
CREATE INDEX ix_issues_date ON issues (issue_date);
CREATE INDEX ix_feedback_date ON feedback_notes (feedback_date);
CREATE INDEX ix_notes_date ON general_notes (note_date);
CREATE INDEX ix_tasks_created ON tasks (created_at);
CREATE INDEX ix_issues_created ON issues (created_at);
CREATE INDEX ix_feedback_created ON feedback_notes (created_at);
CREATE INDEX ix_notes_created ON general_notes (created_at);

-- Analytics "issues resolved per period" / average days to resolve.
CREATE INDEX ix_issues_recruit_resolved ON issues (recruit_id, resolved_at);

-- Notes by recruit and date range (search date filters, analytics, last-activity lookups).
CREATE INDEX ix_notes_recruit_date ON general_notes (recruit_id, note_date);
