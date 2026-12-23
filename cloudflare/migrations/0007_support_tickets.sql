CREATE TABLE IF NOT EXISTS support_tickets (
 id TEXT PRIMARY KEY,
 install_id TEXT NOT NULL,
 subject TEXT NOT NULL,
 status TEXT NOT NULL DEFAULT 'open',
 created_at TEXT NOT NULL,
 updated_at TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_support_tickets_install ON support_tickets(install_id, updated_at);
CREATE INDEX IF NOT EXISTS idx_support_tickets_status ON support_tickets(status, updated_at);
CREATE TABLE IF NOT EXISTS support_messages (
 id TEXT PRIMARY KEY,
 ticket_id TEXT NOT NULL,
 sender_type TEXT NOT NULL CHECK(sender_type IN ('user','admin')),
 message TEXT NOT NULL,
 created_at TEXT NOT NULL,
 FOREIGN KEY(ticket_id) REFERENCES support_tickets(id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS idx_support_messages_ticket ON support_messages(ticket_id, created_at);
