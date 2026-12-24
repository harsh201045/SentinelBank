-- The outbox code is now shared by several services (messaging-common), and one outbox
-- can feed several topics. Events still waiting here are all user-activity events.

ALTER TABLE activity_outbox RENAME TO outbox;
ALTER TABLE outbox ADD COLUMN topic TEXT NOT NULL DEFAULT 'user-activity';
ALTER TABLE outbox ALTER COLUMN topic DROP DEFAULT;
