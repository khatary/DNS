CREATE TABLE IF NOT EXISTS installations (
  install_id TEXT PRIMARY KEY,
  app_id TEXT NOT NULL,
  version_name TEXT NOT NULL,
  version_code INTEGER NOT NULL,
  first_seen TEXT NOT NULL,
  last_seen TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_installations_last_seen
  ON installations(last_seen);

CREATE INDEX IF NOT EXISTS idx_installations_version
  ON installations(version_code, version_name);
