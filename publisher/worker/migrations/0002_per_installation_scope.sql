CREATE TABLE IF NOT EXISTS publisher_clients (
  client_id TEXT PRIMARY KEY,
  token_hash TEXT NOT NULL,
  created_at INTEGER NOT NULL,
  last_seen_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS connected_accounts_v2 (
  client_id TEXT NOT NULL,
  platform TEXT NOT NULL,
  token_json TEXT NOT NULL,
  updated_at INTEGER NOT NULL,
  PRIMARY KEY (client_id, platform)
);

CREATE TABLE IF NOT EXISTS publish_history_v2 (
  id TEXT PRIMARY KEY,
  client_id TEXT NOT NULL,
  platform TEXT NOT NULL,
  title TEXT NOT NULL,
  remote_id TEXT,
  remote_url TEXT,
  status TEXT NOT NULL,
  created_at INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS publish_history_v2_client_created
  ON publish_history_v2(client_id, created_at DESC);

CREATE TABLE IF NOT EXISTS oauth_states (
  nonce TEXT PRIMARY KEY,
  client_id TEXT NOT NULL,
  platform TEXT NOT NULL,
  expires_at INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS oauth_states_expiry ON oauth_states(expires_at);
