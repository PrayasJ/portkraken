CREATE TABLE IF NOT EXISTS installs (
  install TEXT PRIMARY KEY, app TEXT, device TEXT, chip TEXT, android INTEGER, country TEXT, first TEXT, last TEXT
);
CREATE TABLE IF NOT EXISTS reports (
  at TEXT, app TEXT, country TEXT, device TEXT, chip TEXT, android INTEGER, memory INTEGER, gpu INTEGER, game TEXT, title TEXT,
  height INTEGER, lim INTEGER, details INTEGER, sharp INTEGER, generate INTEGER, fps INTEGER, slow INTEGER, heat REAL, seconds INTEGER, worked INTEGER DEFAULT 1, sender TEXT
);
CREATE INDEX IF NOT EXISTS reports_chip ON reports (chip);
CREATE TABLE IF NOT EXISTS bugs (
  at TEXT, app TEXT, country TEXT, device TEXT, chip TEXT, android INTEGER, game TEXT, said TEXT, log TEXT
);
CREATE TABLE IF NOT EXISTS ports (at TEXT, country TEXT, kind TEXT, port TEXT, fork TEXT, sent TEXT);
CREATE TABLE IF NOT EXISTS notices (
  id TEXT PRIMARY KEY, title TEXT, message TEXT NOT NULL, level TEXT DEFAULT 'info', min_version TEXT, max_version TEXT, live INTEGER DEFAULT 1
);
CREATE TABLE IF NOT EXISTS fixes (body TEXT NOT NULL, signature TEXT NOT NULL);
