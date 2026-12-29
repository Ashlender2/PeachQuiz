package app.quiz.desktop;

import app.quiz.core.model.AnswerMode;
import app.quiz.core.model.AnswerRecord;
import app.quiz.core.model.Bank;
import app.quiz.core.model.Chapter;
import app.quiz.core.model.Question;
import app.quiz.core.model.QuestionStatus;
import app.quiz.core.model.WrongQuestion;
import app.quiz.core.repo.QuizRepository;
import app.quiz.core.repo.SqliteSchema;
import app.quiz.core.util.OptionsJson;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/** JDBC + SQLite implementation (single connection, not thread-safe). Creates tables on open. */
public class SqliteQuizRepository implements QuizRepository, AutoCloseable {
    private static final String Q_COLS =
            "q.id, q.bank_id, q.chapter_id, q.order_no, q.stem, q.options, q.answer, q.explanation, "
                    + "q.status, q.last_user_answer, q.is_correct, q.answered_at";
    private static final String Q_FROM = " FROM question q JOIN chapter c ON c.id = q.chapter_id ";
    private static final String Q_ORDER = " ORDER BY c.order_no, q.order_no, q.id";

    private final Connection conn;
    private int txDepth = 0;

    public SqliteQuizRepository(Connection conn) {
        this.conn = conn;
        init();
    }

    /** Opens (creating if needed) a database file. */
    public static SqliteQuizRepository open(Path dbFile) {
        try {
            return new SqliteQuizRepository(DriverManager.getConnection("jdbc:sqlite:" + dbFile.toAbsolutePath()));
        } catch (SQLException e) {
            throw new IllegalStateException("无法打开数据库: " + e.getMessage(), e);
        }
    }

    public static SqliteQuizRepository openInMemory() {
        try {
            return new SqliteQuizRepository(DriverManager.getConnection("jdbc:sqlite::memory:"));
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private void init() {
        try (Statement st = conn.createStatement()) {
            st.execute("PRAGMA foreign_keys = ON");
            for (String ddl : SqliteSchema.STATEMENTS) {
                st.execute(ddl);
            }
            st.execute("PRAGMA user_version = " + SqliteSchema.VERSION);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public void close() {
        try {
            conn.close();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------ tx

    @Override
    public <T> T inTransaction(Supplier<T> work) {
        try {
            if (txDepth > 0) {
                txDepth++;
                try {
                    return work.get();
                } finally {
                    txDepth--;
                }
            }
            conn.setAutoCommit(false);
            txDepth = 1;
            try {
                T r = work.get();
                conn.commit();
                return r;
            } catch (RuntimeException e) {
                conn.rollback();
                throw e;
            } finally {
                txDepth = 0;
                conn.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------ helpers

    private interface Binder {
        void bind(PreparedStatement ps) throws SQLException;
    }

    private interface Mapper<T> {
        T map(ResultSet rs) throws SQLException;
    }

    private int update(String sql, Binder b) {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            b.bind(ps);
            return ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private long insert(String sql, Binder b) {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            b.bind(ps);
            ps.executeUpdate();
            try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery("SELECT last_insert_rowid()")) {
                rs.next();
                return rs.getLong(1);
            }
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private <T> List<T> query(String sql, Binder b, Mapper<T> m) {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            b.bind(ps);
            try (ResultSet rs = ps.executeQuery()) {
                List<T> list = new ArrayList<>();
                while (rs.next()) {
                    list.add(m.map(rs));
                }
                return list;
            }
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private int count(String sql, Binder b) {
        return query(sql, b, rs -> rs.getInt(1)).get(0);
    }

    private static String inClause(Collection<Long> ids) {
        StringBuilder sb = new StringBuilder("(");
        for (int i = 0; i < ids.size(); i++) {
            sb.append(i == 0 ? "?" : ",?");
        }
        return sb.append(')').toString();
    }

    private static int bindIds(PreparedStatement ps, int idx, Collection<Long> ids) throws SQLException {
        for (Long id : ids) {
            ps.setLong(idx++, id);
        }
        return idx;
    }

    private static boolean none(Collection<Long> ids) {
        return ids == null || ids.isEmpty();
    }

    // ------------------------------------------------------------ banks

    @Override
    public long insertBank(String name, long createdAt) {
        return insert("INSERT INTO bank(name, question_count, created_at) VALUES (?,0,?)", ps -> {
            ps.setString(1, name);
            ps.setLong(2, createdAt);
        });
    }

    @Override
    public void updateBankQuestionCount(long bankId, int questionCount) {
        update("UPDATE bank SET question_count=? WHERE id=?", ps -> {
            ps.setInt(1, questionCount);
            ps.setLong(2, bankId);
        });
    }

    @Override
    public void updateBankName(long bankId, String name) {
        update("UPDATE bank SET name=? WHERE id=?", ps -> {
            ps.setString(1, name);
            ps.setLong(2, bankId);
        });
    }

    private static Bank bank(ResultSet rs) throws SQLException {
        return new Bank(rs.getLong(1), rs.getString(2), rs.getInt(3), rs.getLong(4));
    }

    @Override
    public List<Bank> listBanks() {
        return query("SELECT id,name,question_count,created_at FROM bank ORDER BY id", ps -> { }, SqliteQuizRepository::bank);
    }

    @Override
    public Optional<Bank> findBank(long bankId) {
        return query("SELECT id,name,question_count,created_at FROM bank WHERE id=?",
                ps -> ps.setLong(1, bankId), SqliteQuizRepository::bank).stream().findFirst();
    }

    @Override
    public void deleteBank(long bankId) {
        update("DELETE FROM bank WHERE id=?", ps -> ps.setLong(1, bankId)); // cascades
    }

    // ------------------------------------------------------------ chapters

    @Override
    public long insertChapter(Chapter c) {
        return insert("INSERT INTO chapter(bank_id,title,order_no) VALUES (?,?,?)", ps -> {
            ps.setLong(1, c.bankId);
            ps.setString(2, c.title);
            ps.setInt(3, c.orderNo);
        });
    }

    @Override
    public List<Chapter> listChapters(long bankId) {
        return query("SELECT id,bank_id,title,order_no FROM chapter WHERE bank_id=? ORDER BY order_no, id",
                ps -> ps.setLong(1, bankId),
                rs -> new Chapter(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getInt(4)));
    }

    // ------------------------------------------------------------ questions

    @Override
    public long insertQuestion(Question q) {
        return insert("INSERT INTO question(bank_id,chapter_id,order_no,stem,options,answer,explanation,"
                + "status,last_user_answer,is_correct,answered_at) VALUES (?,?,?,?,?,?,?,?,?,?,?)", ps -> {
            ps.setLong(1, q.bankId);
            ps.setLong(2, q.chapterId);
            ps.setInt(3, q.orderNo);
            ps.setString(4, q.stem);
            ps.setString(5, OptionsJson.encode(q.options));
            ps.setString(6, q.answer);
            ps.setString(7, q.explanation);
            ps.setString(8, q.status.name());
            ps.setString(9, q.lastUserAnswer);
            if (q.isCorrect == null) {
                ps.setNull(10, Types.INTEGER);
            } else {
                ps.setInt(10, q.isCorrect ? 1 : 0);
            }
            if (q.answeredAt == null) {
                ps.setNull(11, Types.INTEGER);
            } else {
                ps.setLong(11, q.answeredAt);
            }
        });
    }

    private static Question question(ResultSet rs) throws SQLException {
        Question q = new Question();
        q.id = rs.getLong(1);
        q.bankId = rs.getLong(2);
        q.chapterId = rs.getLong(3);
        q.orderNo = rs.getInt(4);
        q.stem = rs.getString(5);
        q.options = OptionsJson.decode(rs.getString(6));
        q.answer = rs.getString(7);
        q.explanation = rs.getString(8);
        q.status = QuestionStatus.valueOf(rs.getString(9));
        q.lastUserAnswer = rs.getString(10);
        int ic = rs.getInt(11);
        q.isCorrect = rs.wasNull() ? null : ic != 0;
        long at = rs.getLong(12);
        q.answeredAt = rs.wasNull() ? null : at;
        return q;
    }

    @Override
    public Optional<Question> findQuestion(long questionId) {
        return query("SELECT " + Q_COLS + Q_FROM + "WHERE q.id=?", ps -> ps.setLong(1, questionId),
                SqliteQuizRepository::question).stream().findFirst();
    }

    @Override
    public List<Question> listQuestions(long bankId, Collection<Long> chapterIds) {
        boolean all = none(chapterIds);
        String sql = "SELECT " + Q_COLS + Q_FROM + "WHERE q.bank_id=?"
                + (all ? "" : " AND q.chapter_id IN " + inClause(chapterIds)) + Q_ORDER;
        return query(sql, ps -> {
            ps.setLong(1, bankId);
            if (!all) {
                bindIds(ps, 2, chapterIds);
            }
        }, SqliteQuizRepository::question);
    }

    @Override
    public Optional<Question> findNextUndone(long bankId, Long chapterId) {
        String sql = "SELECT " + Q_COLS + Q_FROM + "WHERE q.bank_id=? AND q.status='UNDONE'"
                + (chapterId == null ? "" : " AND q.chapter_id=?") + Q_ORDER + " LIMIT 1";
        return query(sql, ps -> {
            ps.setLong(1, bankId);
            if (chapterId != null) {
                ps.setLong(2, chapterId);
            }
        }, SqliteQuizRepository::question).stream().findFirst();
    }

    @Override
    public int countQuestions(long bankId, Long chapterId, QuestionStatus status) {
        String sql = "SELECT COUNT(*) FROM question WHERE bank_id=?"
                + (chapterId == null ? "" : " AND chapter_id=?")
                + (status == null ? "" : " AND status=?");
        return count(sql, ps -> {
            int i = 1;
            ps.setLong(i++, bankId);
            if (chapterId != null) {
                ps.setLong(i++, chapterId);
            }
            if (status != null) {
                ps.setString(i, status.name());
            }
        });
    }

    @Override
    public void updateQuestionAnswerState(Question q) {
        update("UPDATE question SET status=?, last_user_answer=?, is_correct=?, answered_at=? WHERE id=?", ps -> {
            ps.setString(1, q.status.name());
            ps.setString(2, q.lastUserAnswer);
            if (q.isCorrect == null) {
                ps.setNull(3, Types.INTEGER);
            } else {
                ps.setInt(3, q.isCorrect ? 1 : 0);
            }
            if (q.answeredAt == null) {
                ps.setNull(4, Types.INTEGER);
            } else {
                ps.setLong(4, q.answeredAt);
            }
            ps.setLong(5, q.id);
        });
    }

    @Override
    public int resetQuestions(Collection<Long> questionIds) {
        if (none(questionIds)) {
            return 0;
        }
        return update("UPDATE question SET status='UNDONE' WHERE id IN " + inClause(questionIds),
                ps -> bindIds(ps, 1, questionIds));
    }

    // ------------------------------------------------------------ wrong book

    private static WrongQuestion wrong(ResultSet rs) throws SQLException {
        WrongQuestion w = new WrongQuestion();
        w.id = rs.getLong(1);
        w.bankId = rs.getLong(2);
        w.chapterId = rs.getLong(3);
        w.questionId = rs.getLong(4);
        w.wrongCount = rs.getInt(5);
        w.lastWrongAt = rs.getLong(6);
        w.lastUserAnswer = rs.getString(7);
        w.resolved = rs.getInt(8) != 0;
        return w;
    }

    private static final String W_COLS =
            "id,bank_id,chapter_id,question_id,wrong_count,last_wrong_at,last_user_answer,resolved";

    @Override
    public Optional<WrongQuestion> findWrongByQuestion(long questionId) {
        return query("SELECT " + W_COLS + " FROM wrong_question WHERE question_id=?",
                ps -> ps.setLong(1, questionId), SqliteQuizRepository::wrong).stream().findFirst();
    }

    @Override
    public void saveWrong(WrongQuestion w) {
        if (w.id == 0) {
            w.id = insert("INSERT INTO wrong_question(bank_id,chapter_id,question_id,wrong_count,last_wrong_at,"
                    + "last_user_answer,resolved) VALUES (?,?,?,?,?,?,?)", ps -> {
                ps.setLong(1, w.bankId);
                ps.setLong(2, w.chapterId);
                ps.setLong(3, w.questionId);
                ps.setInt(4, w.wrongCount);
                ps.setLong(5, w.lastWrongAt);
                ps.setString(6, w.lastUserAnswer);
                ps.setInt(7, w.resolved ? 1 : 0);
            });
        } else {
            update("UPDATE wrong_question SET wrong_count=?, last_wrong_at=?, last_user_answer=?, resolved=? WHERE id=?",
                    ps -> {
                        ps.setInt(1, w.wrongCount);
                        ps.setLong(2, w.lastWrongAt);
                        ps.setString(3, w.lastUserAnswer);
                        ps.setInt(4, w.resolved ? 1 : 0);
                        ps.setLong(5, w.id);
                    });
        }
    }

    @Override
    public List<WrongQuestion> listWrong(long bankId, Collection<Long> chapterIds, boolean includeResolved) {
        boolean all = none(chapterIds);
        String sql = "SELECT " + W_COLS + " FROM wrong_question WHERE bank_id=?"
                + (all ? "" : " AND chapter_id IN " + inClause(chapterIds))
                + (includeResolved ? "" : " AND resolved=0") + " ORDER BY id";
        return query(sql, ps -> {
            ps.setLong(1, bankId);
            if (!all) {
                bindIds(ps, 2, chapterIds);
            }
        }, SqliteQuizRepository::wrong);
    }

    @Override
    public int countWrong(long bankId, Long chapterId, boolean includeResolved) {
        String sql = "SELECT COUNT(*) FROM wrong_question WHERE bank_id=?"
                + (chapterId == null ? "" : " AND chapter_id=?")
                + (includeResolved ? "" : " AND resolved=0");
        return count(sql, ps -> {
            ps.setLong(1, bankId);
            if (chapterId != null) {
                ps.setLong(2, chapterId);
            }
        });
    }

    // ------------------------------------------------------------ history

    @Override
    public void insertAnswerRecord(AnswerRecord r) {
        r.id = insert("INSERT INTO answer_record(bank_id,question_id,mode,user_answer,is_correct,answered_at) "
                + "VALUES (?,?,?,?,?,?)", ps -> {
            ps.setLong(1, r.bankId);
            ps.setLong(2, r.questionId);
            ps.setString(3, r.mode.name());
            ps.setString(4, r.userAnswer);
            ps.setInt(5, r.isCorrect ? 1 : 0);
            ps.setLong(6, r.answeredAt);
        });
    }

    @Override
    public List<AnswerRecord> listAnswerRecords(long questionId) {
        return query("SELECT id,bank_id,question_id,mode,user_answer,is_correct,answered_at FROM answer_record "
                + "WHERE question_id=? ORDER BY id", ps -> ps.setLong(1, questionId), rs -> {
            AnswerRecord r = new AnswerRecord();
            r.id = rs.getLong(1);
            r.bankId = rs.getLong(2);
            r.questionId = rs.getLong(3);
            r.mode = AnswerMode.valueOf(rs.getString(4));
            r.userAnswer = rs.getString(5);
            r.isCorrect = rs.getInt(6) != 0;
            r.answeredAt = rs.getLong(7);
            return r;
        });
    }
}
