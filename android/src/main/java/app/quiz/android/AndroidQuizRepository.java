package app.quiz.android;

import android.database.Cursor;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;

import app.quiz.core.model.AnswerMode;
import app.quiz.core.model.AnswerRecord;
import app.quiz.core.model.Bank;
import app.quiz.core.model.Chapter;
import app.quiz.core.model.Question;
import app.quiz.core.model.QuestionStatus;
import app.quiz.core.model.WrongQuestion;
import app.quiz.core.repo.QuizRepository;
import app.quiz.core.util.OptionsJson;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Android SQLiteDatabase implementation of {@link QuizRepository}; same SQL/schema as the desktop
 * JDBC one. Usage:
 * <pre>
 *   SQLiteDatabase db = new QuizOpenHelper(context, "quiz.db").getWritableDatabase();
 *   QuizService service = new QuizService(new AndroidQuizRepository(db));
 * </pre>
 * Call from a background thread (SQLite I/O). Not compiled against a real device here: it is
 * built against android.jar stubs only.
 */
public class AndroidQuizRepository implements QuizRepository {
    private static final String Q_COLS =
            "q.id, q.bank_id, q.chapter_id, q.order_no, q.stem, q.options, q.answer, q.explanation, "
                    + "q.status, q.last_user_answer, q.is_correct, q.answered_at";
    private static final String Q_FROM = " FROM question q JOIN chapter c ON c.id = q.chapter_id ";
    private static final String Q_ORDER = " ORDER BY c.order_no, q.order_no, q.id";
    private static final String W_COLS =
            "id,bank_id,chapter_id,question_id,wrong_count,last_wrong_at,last_user_answer,resolved";

    private final SQLiteDatabase db;

    public AndroidQuizRepository(SQLiteDatabase db) {
        this.db = db;
    }

    private interface Mapper<T> {
        T map(Cursor c);
    }

    private <T> List<T> query(String sql, List<Object> args, Mapper<T> m) {
        String[] a = new String[args.size()];
        for (int i = 0; i < a.length; i++) {
            a[i] = String.valueOf(args.get(i));
        }
        List<T> list = new ArrayList<>();
        try (Cursor c = db.rawQuery(sql, a)) {
            while (c.moveToNext()) {
                list.add(m.map(c));
            }
        }
        return list;
    }

    private long insert(String sql, Object... args) {
        db.execSQL(sql, args);
        return DatabaseUtils.longForQuery(db, "SELECT last_insert_rowid()", null);
    }

    private static List<Object> args(Object... a) {
        List<Object> l = new ArrayList<>();
        for (Object o : a) {
            l.add(o);
        }
        return l;
    }

    private static String in(Collection<Long> ids) {
        StringBuilder sb = new StringBuilder("(");
        for (int i = 0; i < ids.size(); i++) {
            sb.append(i == 0 ? "?" : ",?");
        }
        return sb.append(')').toString();
    }

    private static boolean none(Collection<Long> ids) {
        return ids == null || ids.isEmpty();
    }

    private static Object nz(Boolean b) {
        return b == null ? null : (b ? 1 : 0);
    }

    @Override
    public <T> T inTransaction(Supplier<T> work) {
        db.beginTransaction(); // nestable
        try {
            T r = work.get();
            db.setTransactionSuccessful();
            return r;
        } finally {
            db.endTransaction();
        }
    }

    // ---- banks
    @Override
    public long insertBank(String name, long createdAt) {
        return insert("INSERT INTO bank(name, question_count, created_at) VALUES (?,0,?)", name, createdAt);
    }

    @Override
    public void updateBankQuestionCount(long bankId, int questionCount) {
        db.execSQL("UPDATE bank SET question_count=? WHERE id=?", new Object[]{questionCount, bankId});
    }

    @Override
    public void updateBankName(long bankId, String name) {
        db.execSQL("UPDATE bank SET name=? WHERE id=?", new Object[]{name, bankId});
    }

    private static Bank bank(Cursor c) {
        return new Bank(c.getLong(0), c.getString(1), c.getInt(2), c.getLong(3));
    }

    @Override
    public List<Bank> listBanks() {
        return query("SELECT id,name,question_count,created_at FROM bank ORDER BY id", args(), AndroidQuizRepository::bank);
    }

    @Override
    public Optional<Bank> findBank(long bankId) {
        return query("SELECT id,name,question_count,created_at FROM bank WHERE id=?", args(bankId),
                AndroidQuizRepository::bank).stream().findFirst();
    }

    @Override
    public void deleteBank(long bankId) {
        db.execSQL("DELETE FROM bank WHERE id=?", new Object[]{bankId}); // cascades
    }

    // ---- chapters
    @Override
    public long insertChapter(Chapter c) {
        return insert("INSERT INTO chapter(bank_id,title,order_no) VALUES (?,?,?)", c.bankId, c.title, c.orderNo);
    }

    @Override
    public List<Chapter> listChapters(long bankId) {
        return query("SELECT id,bank_id,title,order_no FROM chapter WHERE bank_id=? ORDER BY order_no, id",
                args(bankId), c -> new Chapter(c.getLong(0), c.getLong(1), c.getString(2), c.getInt(3)));
    }

    // ---- questions
    @Override
    public long insertQuestion(Question q) {
        return insert("INSERT INTO question(bank_id,chapter_id,order_no,stem,options,answer,explanation,"
                        + "status,last_user_answer,is_correct,answered_at) VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                q.bankId, q.chapterId, q.orderNo, q.stem, OptionsJson.encode(q.options), q.answer, q.explanation,
                q.status.name(), q.lastUserAnswer, nz(q.isCorrect), q.answeredAt);
    }

    private static Question question(Cursor c) {
        Question q = new Question();
        q.id = c.getLong(0);
        q.bankId = c.getLong(1);
        q.chapterId = c.getLong(2);
        q.orderNo = c.getInt(3);
        q.stem = c.getString(4);
        q.options = OptionsJson.decode(c.getString(5));
        q.answer = c.getString(6);
        q.explanation = c.getString(7);
        q.status = QuestionStatus.valueOf(c.getString(8));
        q.lastUserAnswer = c.isNull(9) ? null : c.getString(9);
        q.isCorrect = c.isNull(10) ? null : c.getInt(10) != 0;
        q.answeredAt = c.isNull(11) ? null : c.getLong(11);
        return q;
    }

    @Override
    public Optional<Question> findQuestion(long questionId) {
        return query("SELECT " + Q_COLS + Q_FROM + "WHERE q.id=?", args(questionId),
                AndroidQuizRepository::question).stream().findFirst();
    }

    @Override
    public List<Question> listQuestions(long bankId, Collection<Long> chapterIds) {
        List<Object> a = args(bankId);
        String sql = "SELECT " + Q_COLS + Q_FROM + "WHERE q.bank_id=?";
        if (!none(chapterIds)) {
            sql += " AND q.chapter_id IN " + in(chapterIds);
            a.addAll(chapterIds);
        }
        return query(sql + Q_ORDER, a, AndroidQuizRepository::question);
    }

    @Override
    public Optional<Question> findNextUndone(long bankId, Long chapterId) {
        List<Object> a = args(bankId);
        String sql = "SELECT " + Q_COLS + Q_FROM + "WHERE q.bank_id=? AND q.status='UNDONE'";
        if (chapterId != null) {
            sql += " AND q.chapter_id=?";
            a.add(chapterId);
        }
        return query(sql + Q_ORDER + " LIMIT 1", a, AndroidQuizRepository::question).stream().findFirst();
    }

    @Override
    public int countQuestions(long bankId, Long chapterId, QuestionStatus status) {
        List<Object> a = args(bankId);
        String sql = "SELECT COUNT(*) FROM question WHERE bank_id=?";
        if (chapterId != null) {
            sql += " AND chapter_id=?";
            a.add(chapterId);
        }
        if (status != null) {
            sql += " AND status=?";
            a.add(status.name());
        }
        return query(sql, a, c -> c.getInt(0)).get(0);
    }

    @Override
    public void updateQuestionAnswerState(Question q) {
        db.execSQL("UPDATE question SET status=?, last_user_answer=?, is_correct=?, answered_at=? WHERE id=?",
                new Object[]{q.status.name(), q.lastUserAnswer, nz(q.isCorrect), q.answeredAt, q.id});
    }

    @Override
    public int resetQuestions(Collection<Long> questionIds) {
        if (none(questionIds)) {
            return 0;
        }
        db.execSQL("UPDATE question SET status='UNDONE' WHERE id IN " + in(questionIds), questionIds.toArray());
        return (int) DatabaseUtils.longForQuery(db, "SELECT changes()", null);
    }

    // ---- wrong book
    private static WrongQuestion wrong(Cursor c) {
        WrongQuestion w = new WrongQuestion();
        w.id = c.getLong(0);
        w.bankId = c.getLong(1);
        w.chapterId = c.getLong(2);
        w.questionId = c.getLong(3);
        w.wrongCount = c.getInt(4);
        w.lastWrongAt = c.getLong(5);
        w.lastUserAnswer = c.isNull(6) ? null : c.getString(6);
        w.resolved = c.getInt(7) != 0;
        return w;
    }

    @Override
    public Optional<WrongQuestion> findWrongByQuestion(long questionId) {
        return query("SELECT " + W_COLS + " FROM wrong_question WHERE question_id=?", args(questionId),
                AndroidQuizRepository::wrong).stream().findFirst();
    }

    @Override
    public void saveWrong(WrongQuestion w) {
        if (w.id == 0) {
            w.id = insert("INSERT INTO wrong_question(bank_id,chapter_id,question_id,wrong_count,last_wrong_at,"
                            + "last_user_answer,resolved) VALUES (?,?,?,?,?,?,?)",
                    w.bankId, w.chapterId, w.questionId, w.wrongCount, w.lastWrongAt, w.lastUserAnswer,
                    w.resolved ? 1 : 0);
        } else {
            db.execSQL("UPDATE wrong_question SET wrong_count=?, last_wrong_at=?, last_user_answer=?, resolved=? WHERE id=?",
                    new Object[]{w.wrongCount, w.lastWrongAt, w.lastUserAnswer, w.resolved ? 1 : 0, w.id});
        }
    }

    @Override
    public List<WrongQuestion> listWrong(long bankId, Collection<Long> chapterIds, boolean includeResolved) {
        List<Object> a = args(bankId);
        String sql = "SELECT " + W_COLS + " FROM wrong_question WHERE bank_id=?";
        if (!none(chapterIds)) {
            sql += " AND chapter_id IN " + in(chapterIds);
            a.addAll(chapterIds);
        }
        if (!includeResolved) {
            sql += " AND resolved=0";
        }
        return query(sql + " ORDER BY id", a, AndroidQuizRepository::wrong);
    }

    @Override
    public int countWrong(long bankId, Long chapterId, boolean includeResolved) {
        List<Object> a = args(bankId);
        String sql = "SELECT COUNT(*) FROM wrong_question WHERE bank_id=?";
        if (chapterId != null) {
            sql += " AND chapter_id=?";
            a.add(chapterId);
        }
        if (!includeResolved) {
            sql += " AND resolved=0";
        }
        return query(sql, a, c -> c.getInt(0)).get(0);
    }

    // ---- history
    @Override
    public void insertAnswerRecord(AnswerRecord r) {
        r.id = insert("INSERT INTO answer_record(bank_id,question_id,mode,user_answer,is_correct,answered_at) "
                        + "VALUES (?,?,?,?,?,?)",
                r.bankId, r.questionId, r.mode.name(), r.userAnswer, r.isCorrect ? 1 : 0, r.answeredAt);
    }

    @Override
    public List<AnswerRecord> listAnswerRecords(long questionId) {
        return query("SELECT id,bank_id,question_id,mode,user_answer,is_correct,answered_at FROM answer_record "
                + "WHERE question_id=? ORDER BY id", args(questionId), c -> {
            AnswerRecord r = new AnswerRecord();
            r.id = c.getLong(0);
            r.bankId = c.getLong(1);
            r.questionId = c.getLong(2);
            r.mode = AnswerMode.valueOf(c.getString(3));
            r.userAnswer = c.getString(4);
            r.isCorrect = c.getInt(5) != 0;
            r.answeredAt = c.getLong(6);
            return r;
        });
    }
}
