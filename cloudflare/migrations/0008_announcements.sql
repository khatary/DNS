CREATE TABLE IF NOT EXISTS announcements (
 id TEXT PRIMARY KEY,
 title TEXT NOT NULL,
 message TEXT NOT NULL,
 active INTEGER NOT NULL DEFAULT 1,
 created_at TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_announcements_active ON announcements(active, created_at);
CREATE TABLE IF NOT EXISTS announcement_deliveries (
 announcement_id TEXT NOT NULL,
 install_id TEXT NOT NULL,
 shown_at TEXT NOT NULL,
 PRIMARY KEY (announcement_id, install_id),
 FOREIGN KEY (announcement_id) REFERENCES announcements(id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS idx_announcement_deliveries_install ON announcement_deliveries(install_id, shown_at);
