-- Support anonymous recruit-to-manager feedback with k-anonymous aggregation.

ALTER TABLE feedback ADD COLUMN is_anonymous BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE feedback ADD CONSTRAINT ck_feedback_anon_direction CHECK (NOT is_anonymous OR direction = 'RECRUIT_TO_MANAGER');
CREATE INDEX ix_feedback_anon_recipient ON feedback (recipient_id, is_anonymous, created_at);
