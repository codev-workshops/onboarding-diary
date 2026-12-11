-- Composite indexes for scoped, date-filtered global search queries.

CREATE INDEX ix_tasks_recruit_created ON tasks (recruit_id, created_at);
CREATE INDEX ix_issues_reporter_created ON issues (reporter_id, created_at);
CREATE INDEX ix_issues_assignee_created ON issues (assignee_id, created_at);
CREATE INDEX ix_feedback_recipient_created ON feedback (recipient_id, created_at);
CREATE INDEX ix_feedback_author_created ON feedback (author_id, created_at);
CREATE INDEX ix_notes_author_priv_date ON notes (author_id, is_private, entry_date);
