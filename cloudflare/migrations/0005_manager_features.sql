CREATE TABLE IF NOT EXISTS user_controls (
  install_id TEXT PRIMARY KEY,
  blocked INTEGER NOT NULL DEFAULT 0,
  reason TEXT NOT NULL DEFAULT '',
  updated_at TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS vip_subscriptions (
  id TEXT PRIMARY KEY,
  install_id TEXT NOT NULL,
  starts_at TEXT NOT NULL,
  ends_at TEXT NOT NULL,
  status TEXT NOT NULL DEFAULT 'active',
  note TEXT NOT NULL DEFAULT '',
  created_at TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_vip_install ON vip_subscriptions(install_id, ends_at);
CREATE TABLE IF NOT EXISTS app_updates (
  id TEXT PRIMARY KEY,
  version_name TEXT NOT NULL,
  version_code INTEGER NOT NULL,
  apk_url TEXT NOT NULL,
  notes TEXT NOT NULL DEFAULT '',
  force_update INTEGER NOT NULL DEFAULT 0,
  active INTEGER NOT NULL DEFAULT 1,
  created_at TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS live_sessions (
  install_id TEXT PRIMARY KEY,
  app_foreground INTEGER NOT NULL DEFAULT 0,
  vpn_connected INTEGER NOT NULL DEFAULT 0,
  last_seen TEXT NOT NULL,
  version_name TEXT NOT NULL DEFAULT ''
);
CREATE INDEX IF NOT EXISTS idx_live_sessions_seen ON live_sessions(last_seen);
