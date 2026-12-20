-- Quiz database schema (SQLite 3). Created automatically on startup by both the desktop and the
-- Android repository from app.quiz.core.repo.SqliteSchema (this file mirrors it for reference/tools).
-- PRAGMA foreign_keys=ON must be enabled per connection; PRAGMA user_version = 1.

CREATE TABLE IF NOT EXISTS bank (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  name TEXT NOT NULL,
  question_count INTEGER NOT NULL DEFAULT 0,
  created_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS chapter (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  bank_id INTEGER NOT NULL REFERENCES bank(id) ON DELETE CASCADE,
  title TEXT NOT NULL,
  order_no INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS question (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  bank_id INTEGER NOT NULL REFERENCES bank(id) ON DELETE CASCADE,
  chapter_id INTEGER NOT NULL REFERENCES chapter(id) ON DELETE CASCADE,
  order_no INTEGER NOT NULL,
  stem TEXT NOT NULL,
  options TEXT NOT NULL,            -- JSON object {"A":"..","B":".."}
  answer TEXT NOT NULL,             -- normalized, e.g. "A" or "ABC"
  explanation TEXT NOT NULL,
  status TEXT NOT NULL DEFAULT 'UNDONE',   -- UNDONE | DONE
  last_user_answer TEXT,
  is_correct INTEGER,
  answered_at INTEGER
);

CREATE TABLE IF NOT EXISTS wrong_question (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  bank_id INTEGER NOT NULL REFERENCES bank(id) ON DELETE CASCADE,
  chapter_id INTEGER NOT NULL,
  question_id INTEGER NOT NULL UNIQUE REFERENCES question(id) ON DELETE CASCADE,
  wrong_count INTEGER NOT NULL DEFAULT 0,
  last_wrong_at INTEGER NOT NULL,
  last_user_answer TEXT,
  resolved INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS answer_record (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  bank_id INTEGER NOT NULL REFERENCES bank(id) ON DELETE CASCADE,
  question_id INTEGER NOT NULL REFERENCES question(id) ON DELETE CASCADE,
  mode TEXT NOT NULL,               -- PRACTICE | QUICK
  user_answer TEXT NOT NULL,
  is_correct INTEGER NOT NULL,
  answered_at INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_chapter_bank ON chapter(bank_id, order_no);
CREATE INDEX IF NOT EXISTS idx_question_chapter ON question(bank_id, chapter_id, order_no);
CREATE INDEX IF NOT EXISTS idx_question_status ON question(bank_id, status);
CREATE INDEX IF NOT EXISTS idx_wrong_bank ON wrong_question(bank_id, chapter_id, resolved);
CREATE INDEX IF NOT EXISTS idx_record_question ON answer_record(question_id);
