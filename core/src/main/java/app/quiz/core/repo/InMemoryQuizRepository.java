package app.quiz.core.repo;

import app.quiz.core.model.AnswerRecord;
import app.quiz.core.model.Bank;
import app.quiz.core.model.Chapter;
import app.quiz.core.model.Question;
import app.quiz.core.model.QuestionStatus;
import app.quiz.core.model.WrongQuestion;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

/** Reference/test implementation without persistence or rollback. */
public class InMemoryQuizRepository implements QuizRepository {
    private long seq = 0;
    private final Map<Long, Bank> banks = new LinkedHashMap<>();
    private final Map<Long, Chapter> chapters = new LinkedHashMap<>();
    private final Map<Long, Question> questions = new LinkedHashMap<>();
    private final Map<Long, WrongQuestion> wrongs = new LinkedHashMap<>();
    private final List<AnswerRecord> records = new ArrayList<>();

    @Override
    public <T> T inTransaction(Supplier<T> work) {
        return work.get();
    }

    @Override
    public long insertBank(String name, long createdAt) {
        long id = ++seq;
        banks.put(id, new Bank(id, name, 0, createdAt));
        return id;
    }

    @Override
    public void updateBankQuestionCount(long bankId, int questionCount) {
        banks.get(bankId).questionCount = questionCount;
    }

    @Override
    public void updateBankName(long bankId, String name) {
        Bank b = banks.get(bankId);
        if (b != null) b.name = name;
    }

    @Override
    public List<Bank> listBanks() {
        List<Bank> list = new ArrayList<>();
        banks.values().forEach(b -> list.add(b.copy()));
        return list;
    }

    @Override
    public Optional<Bank> findBank(long bankId) {
        return Optional.ofNullable(banks.get(bankId)).map(Bank::copy);
    }

    @Override
    public void deleteBank(long bankId) {
        banks.remove(bankId);
        chapters.values().removeIf(c -> c.bankId == bankId);
        questions.values().removeIf(q -> q.bankId == bankId);
        wrongs.values().removeIf(w -> w.bankId == bankId);
        records.removeIf(r -> r.bankId == bankId);
    }

    @Override
    public long insertChapter(Chapter chapter) {
        Chapter c = chapter.copy();
        c.id = ++seq;
        chapters.put(c.id, c);
        return c.id;
    }

    @Override
    public List<Chapter> listChapters(long bankId) {
        List<Chapter> list = new ArrayList<>();
        for (Chapter c : chapters.values()) {
            if (c.bankId == bankId) {
                list.add(c.copy());
            }
        }
        list.sort(Comparator.comparingInt(c -> c.orderNo));
        return list;
    }

    @Override
    public long insertQuestion(Question question) {
        Question q = question.copy();
        q.id = ++seq;
        questions.put(q.id, q);
        return q.id;
    }

    @Override
    public Optional<Question> findQuestion(long questionId) {
        return Optional.ofNullable(questions.get(questionId)).map(Question::copy);
    }

    private List<Question> ordered(long bankId, Collection<Long> chapterIds) {
        Set<Long> cs = chapterIds == null || chapterIds.isEmpty() ? null : new HashSet<>(chapterIds);
        List<Question> list = new ArrayList<>();
        for (Question q : questions.values()) {
            if (q.bankId == bankId && (cs == null || cs.contains(q.chapterId))) {
                list.add(q);
            }
        }
        list.sort(Comparator.<Question>comparingInt(q -> chapters.get(q.chapterId).orderNo)
                .thenComparingInt(q -> q.orderNo).thenComparingLong(q -> q.id));
        return list;
    }

    @Override
    public List<Question> listQuestions(long bankId, Collection<Long> chapterIds) {
        List<Question> list = new ArrayList<>();
        ordered(bankId, chapterIds).forEach(q -> list.add(q.copy()));
        return list;
    }

    @Override
    public Optional<Question> findNextUndone(long bankId, Long chapterId) {
        for (Question q : ordered(bankId, chapterId == null ? null : List.of(chapterId))) {
            if (q.status == QuestionStatus.UNDONE) {
                return Optional.of(q.copy());
            }
        }
        return Optional.empty();
    }

    @Override
    public int countQuestions(long bankId, Long chapterId, QuestionStatus status) {
        int n = 0;
        for (Question q : ordered(bankId, chapterId == null ? null : List.of(chapterId))) {
            if (status == null || q.status == status) {
                n++;
            }
        }
        return n;
    }

    @Override
    public void updateQuestionAnswerState(Question question) {
        Question q = questions.get(question.id);
        q.status = question.status;
        q.lastUserAnswer = question.lastUserAnswer;
        q.isCorrect = question.isCorrect;
        q.answeredAt = question.answeredAt;
    }

    @Override
    public int resetQuestions(Collection<Long> questionIds) {
        int n = 0;
        for (Long id : questionIds) {
            Question q = questions.get(id);
            if (q != null) {
                q.status = QuestionStatus.UNDONE;
                n++;
            }
        }
        return n;
    }

    @Override
    public Optional<WrongQuestion> findWrongByQuestion(long questionId) {
        for (WrongQuestion w : wrongs.values()) {
            if (w.questionId == questionId) {
                return Optional.of(w.copy());
            }
        }
        return Optional.empty();
    }

    @Override
    public void saveWrong(WrongQuestion wrong) {
        if (wrong.id == 0) {
            wrong.id = ++seq;
        }
        wrongs.put(wrong.id, wrong.copy());
    }

    @Override
    public List<WrongQuestion> listWrong(long bankId, Collection<Long> chapterIds, boolean includeResolved) {
        Set<Long> cs = chapterIds == null || chapterIds.isEmpty() ? null : new HashSet<>(chapterIds);
        List<WrongQuestion> list = new ArrayList<>();
        for (WrongQuestion w : wrongs.values()) {
            if (w.bankId == bankId && (cs == null || cs.contains(w.chapterId)) && (includeResolved || !w.resolved)) {
                list.add(w.copy());
            }
        }
        return list;
    }

    @Override
    public int countWrong(long bankId, Long chapterId, boolean includeResolved) {
        return listWrong(bankId, chapterId == null ? null : List.of(chapterId), includeResolved).size();
    }

    @Override
    public void insertAnswerRecord(AnswerRecord record) {
        record.id = ++seq;
        records.add(record);
    }

    @Override
    public List<AnswerRecord> listAnswerRecords(long questionId) {
        List<AnswerRecord> list = new ArrayList<>();
        for (AnswerRecord r : records) {
            if (r.questionId == questionId) {
                list.add(r);
            }
        }
        return list;
    }
}
