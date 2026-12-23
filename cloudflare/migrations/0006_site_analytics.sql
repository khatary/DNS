CREATE TABLE IF NOT EXISTS site_page_views (
  view_date TEXT NOT NULL,
  page_path TEXT NOT NULL,
  views INTEGER NOT NULL DEFAULT 0,
  unique_visitors INTEGER NOT NULL DEFAULT 0,
  PRIMARY KEY (view_date, page_path)
);
CREATE TABLE IF NOT EXISTS site_view_events (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  view_date TEXT NOT NULL,
  page_path TEXT NOT NULL,
  visitor_hash TEXT NOT NULL DEFAULT '',
  referrer TEXT NOT NULL DEFAULT '',
  created_at TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_site_view_events_date ON site_view_events(view_date);
