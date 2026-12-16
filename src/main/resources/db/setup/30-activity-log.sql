-- The activity log is stored per browser session. The code calls a session a "visit". The demo has no login, and
-- every user selects one of the same four demo users. A log per demo user would show the questions of one user, and
-- the customer messages that they read, to every later user. Each row has the visit id of the session that wrote
-- it. This is a random id and not the id of the HTTP session. A session reads only its own rows, and the rows are
-- deleted when the session ends. An application with real accounts does not need this column, because it can filter
-- the log by the authenticated user.
ALTER TABLE activity_log ADD COLUMN visit_id UUID NOT NULL;
CREATE INDEX ix_activity_log_visit ON activity_log (visit_id, occurred_at);
