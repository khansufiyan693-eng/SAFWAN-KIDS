CREATE TABLE IF NOT EXISTS connected_accounts (platform TEXT PRIMARY KEY, token_json TEXT NOT NULL, updated_at INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS publish_history (id TEXT PRIMARY KEY, platform TEXT NOT NULL, title TEXT NOT NULL, remote_id TEXT, remote_url TEXT, status TEXT NOT NULL, created_at INTEGER NOT NULL);
CREATE INDEX IF NOT EXISTS publish_history_created_at ON publish_history(created_at DESC);
