CREATE TABLE IF NOT EXISTS ads (
 id TEXT PRIMARY KEY,
 title TEXT NOT NULL,
 body TEXT NOT NULL DEFAULT '',
 image_url TEXT NOT NULL DEFAULT '',
 target_url TEXT NOT NULL,
 video_url TEXT NOT NULL DEFAULT '',
 media_type TEXT NOT NULL DEFAULT 'image',
 placement TEXT NOT NULL DEFAULT 'home',
 cta TEXT NOT NULL DEFAULT 'مشاهده',
 start_at TEXT NOT NULL,
 end_at TEXT NOT NULL,
 status TEXT NOT NULL DEFAULT 'active',
 impressions INTEGER NOT NULL DEFAULT 0,
 clicks INTEGER NOT NULL DEFAULT 0,
 created_at TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_ads_schedule ON ads(status, placement, start_at, end_at);
