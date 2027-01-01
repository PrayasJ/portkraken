CREATE TABLE IF NOT EXISTS installs (
  install TEXT PRIMARY KEY, app TEXT, device TEXT, chip TEXT, android INTEGER, country TEXT, first TEXT, last TEXT
);
CREATE TABLE IF NOT EXISTS reports (
  at TEXT, app TEXT, country TEXT, device TEXT, chip TEXT, android INTEGER, memory INTEGER, gpu INTEGER, game TEXT, title TEXT,
  height INTEGER, lim INTEGER, details INTEGER, sharp INTEGER, generate INTEGER, fps INTEGER, slow INTEGER, heat REAL, seconds INTEGER
);
