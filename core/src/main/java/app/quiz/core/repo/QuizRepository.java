package app.quiz.core.repo;

import app.quiz.core.model.AnswerRecord;
import app.quiz.core.model.Bank;
import app.quiz.core.model.Chapter;
import app.quiz.core.model.Question;
import app.quiz.core.model.QuestionStatus;
import app.quiz.core.model.WrongQuestion;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Storage abstraction. Desktop implements it with JDBC, Android with SQLiteDatabase.
 * Implementations are expected to be used from a single thread (or externally synchronized).
 *
 * <p>Conventions: "chapterIds null/empty" means "all chapters"; lists of questions are ordered by
 * chapter order_no then question order_no.
 */
public interface QuizRepository {

    /** Runs work atomically (commit on return, rollback on exception). Must support nesting. */
    <T> T inTransaction(Supplier<T> work);

    // ---- banks
    long insertBank(String name, long createdAt);

    void updateBankQuestionCount(long bankId, int questionCount);

    void updateBankName(long bankId, String name);

    List<Bank> listBanks();

    Optional<Bank> findBank(long bankId);

    /** Deletes the bank and everything under it (chapters, questions, wrong records, history). */
    void deleteBank(long bankId);

    // ---- chapters
    /** @return generated id */
    long insertChapter(Chapter chapter);

    /** Ordered by orderNo. */
    List<Chapter> listChapters(long bankId);

    // ---- questions
    /** @return generated id */
    long insertQuestion(Question question);

    Optional<Question> findQuestion(long questionId);

    List<Question> listQuestions(long bankId, Collection<Long> chapterIds);

    /** First UNDONE question in order; chapterId null = whole bank. */
    Optional<Question> findNextUndone(long bankId, Long chapterId);

    /** chapterId null = whole bank; status null = any. */
    int countQuestions(long bankId, Long chapterId, QuestionStatus status);

    /** Persists status, lastUserAnswer, isCorrect, answeredAt of the question. */
    void updateQuestionAnswerState(Question question);

    /** Sets status=UNDONE for the ids. Nothing else (answer history, wrong records) is touched. */
    int resetQuestions(Collection<Long> questionIds);

    // ---- wrong book
    Optional<WrongQuestion> findWrongByQuestion(long questionId);

    /** Insert when id==0 (id is assigned back into the object), otherwise update. */
    void saveWrong(WrongQuestion wrong);

    List<WrongQuestion> listWrong(long bankId, Collection<Long> chapterIds, boolean includeResolved);

    /** chapterId null = whole bank. */
    int countWrong(long bankId, Long chapterId, boolean includeResolved);

    // ---- history
    void insertAnswerRecord(AnswerRecord record);

    List<AnswerRecord> listAnswerRecords(long questionId);
}
