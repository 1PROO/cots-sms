-- cots-sms / D1 schema
CREATE TABLE IF NOT EXISTS messages (
  id     INTEGER PRIMARY KEY AUTOINCREMENT,
  hash   TEXT UNIQUE NOT NULL,
  ts     INTEGER NOT NULL,
  source TEXT NOT NULL,
  pkg    TEXT NOT NULL,
  sender TEXT NOT NULL,
  body   TEXT NOT NULL,
  gid    TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_messages_ts  ON messages(ts DESC);
CREATE INDEX IF NOT EXISTS idx_messages_pkg ON messages(pkg);

CREATE TABLE IF NOT EXISTS settings (
  k TEXT PRIMARY KEY,
  v TEXT NOT NULL
);
