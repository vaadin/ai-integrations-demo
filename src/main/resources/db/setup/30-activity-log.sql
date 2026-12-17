-- The activity log is stored per browser session, which the code calls a "visit". The demo has no login, so a log per
-- demo user would show the questions of one user, and the customer messages that they read, to every later user.
-- A session reads only the rows with its own visit id, and the rows are deleted when the session ends.
ALTER TABLE activity_log ADD COLUMN visit_id UUID NOT NULL;
CREATE INDEX ix_activity_log_visit ON activity_log (visit_id, occurred_at);
