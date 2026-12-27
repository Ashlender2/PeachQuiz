package app.quiz.core.service;

import app.quiz.core.export.DocxBankWriter;
import app.quiz.core.model.AnswerMode;
import app.quiz.core.model.AnswerRecord;
import app.quiz.core.model.Bank;
import app.quiz.core.model.Chapter;
import app.quiz.core.model.Question;
import app.quiz.core.model.QuestionStatus;
import app.quiz.core.model.WrongQuestion;
import app.quiz.core.parser.BankParser;
import app.quiz.core.parser.DocxBankParser;
import app.quiz.core.parser.ParsedBank;
import app.quiz.core.repo.QuizRepository;
import app.quiz.core.service.Dto.ChapterInfo;
import app.quiz.core.service.Dto.ImportResult;
import app.quiz.core.service.Dto.NextQuestion;
import app.quiz.core.service.Dto.Progress;
import app.quiz.core.service.Dto.QuestionView;
import app.quiz.core.service.Dto.SubmitResult;
import app.quiz.core.service.Dto.WrongQuestionView;
import app.quiz.core.util.AnswerUtil;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Entry point for PC/Android GUIs or CLIs. Pure Java; platform specifics come in through
 * {@link QuizRepository} and {@link BankParser}. Methods never throw for expected problems; they
 * return a failed {@link Result}.
 *
 * <p>Wrong-question strategy: a wrong answer creates/updates the WrongQuestion (wrongCount++,
 * resolved=false). Re-doing the question correctly keeps the record and sets resolved=true.
 * "Wrong book" listing / counting / export / reset work on unresolved records unless stated.
 */
public class QuizService {
    private final QuizRepository repo;
    private final BankParser parser;
    private final DocxBankWriter writer = new DocxBankWriter();
    private final LongSupplier clock;

    public QuizService(QuizRepository repo) {
        this(repo, new DocxBankParser(), System::currentTimeMillis);
    }

    public QuizService(QuizRepository repo, BankParser parser, LongSupplier clock) {
        this.repo = repo;
        this.parser = parser;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ import

    public Result<ImportResult> importBank(String name, InputStream docxStream) {
        if (name == null || name.trim().isEmpty()) {
            return Result.fail("INVALID_ARGUMENT", "题库名不能为空");
        }
        if (docxStream == null) {
            return Result.fail("INVALID_ARGUMENT", "docx 输入流为空");
        }
        ParsedBank.Result parsed;
        try {
            parsed = parser.parse(docxStream);
        } catch (IOException | RuntimeException e) {
            return Result.fail("INVALID_DOCX", "无法读取 docx: " + e.getMessage());
        }
        int ok = parsed.questionCount();
        int failed = parsed.errors().size();
        if (ok == 0) {
            return Result.fail("NO_QUESTIONS", "没有解析出任何有效题目，失败 " + failed + " 题",
                    new ImportResult(0, 0, failed, parsed.errors()));
        }
        return guard(() -> {
            long bankId = repo.inTransaction(() -> {
                long id = repo.insertBank(name.trim(), clock.getAsLong());
                for (ParsedBank.Chapter pc : parsed.chapters()) {
                    long chapterId = repo.insertChapter(new Chapter(0, id, pc.title(), pc.orderNo()));
                    for (ParsedBank.Question pq : pc.questions()) {
                        Question q = new Question();
                        q.bankId = id;
                        q.chapterId = chapterId;
                        q.orderNo = pq.orderNo();
                        q.stem = pq.stem();
                        q.options = new LinkedHashMap<>(pq.options());
                        q.answer = pq.answer();
                        q.explanation = pq.explanation();
                        repo.insertQuestion(q);
                    }
                }
                repo.updateBankQuestionCount(id, ok);
                return id;
            });
            return Result.ok(new ImportResult(bankId, ok, failed, parsed.errors()));
        });
    }

    // ------------------------------------------------------------------ banks / chapters

    public Result<List<Bank>> listBanks() {
        return guard(() -> Result.ok(repo.listBanks()));
    }

    public Result<List<ChapterInfo>> listChapters(long bankId) {
        return guard(() -> {
            if (repo.findBank(bankId).isEmpty()) {
                return notFound("题库", bankId);
            }
            List<ChapterInfo> list = new ArrayList<>();
            for (Chapter c : repo.listChapters(bankId)) {
                int total = repo.countQuestions(bankId, c.id, null);
                int done = repo.countQuestions(bankId, c.id, QuestionStatus.DONE);
                list.add(new ChapterInfo(c, total, done, total - done, repo.countWrong(bankId, c.id, false)));
            }
            return Result.ok(list);
        });
    }

    // ------------------------------------------------------------------ practice

    /** Next UNDONE question (chapter order, question order). Never contains answer/explanation. */
    public Result<NextQuestion> getNextUndoneQuestion(long bankId, Long chapterId) {
        return guard(() -> {
            Result<Void> scope = checkScope(bankId, chapterId);
            if (!scope.success) {
                return Result.fail(scope.code, scope.message);
            }
            return Result.ok(buildNext(bankId, chapterId));
        });
    }

    public Result<SubmitResult> submitAnswer(long bankId, long questionId, String answer, AnswerMode mode,
                                             boolean confirm) {
        return guard(() -> {
            if (mode == null) {
                return Result.fail("INVALID_ARGUMENT", "mode 不能为空");
            }
            Optional<Question> found = repo.findQuestion(questionId);
            if (found.isEmpty() || found.get().bankId != bankId) {
                return notFound("题目", questionId);
            }
            Question q = found.get();
            String user = AnswerUtil.normalize(answer);
            if (user.isEmpty()) {
                return Result.fail("INVALID_ANSWER", "答案为空");
            }
            for (char c : user.toCharArray()) {
                if (!q.options.containsKey(String.valueOf(c))) {
                    return Result.fail("INVALID_ANSWER", "答案不在选项范围内: " + user);
                }
            }
            if (q.status == QuestionStatus.DONE) {
                return Result.fail("ALREADY_DONE", "该题已完成，请先重刷");
            }
            boolean grade = mode == AnswerMode.QUICK || confirm;
            if (!grade) { // PRACTICE, not confirmed: remember only
                q.lastUserAnswer = user;
                repo.updateQuestionAnswerState(q);
                return Result.ok(new SubmitResult(false, null, user, null, null, null));
            }
            boolean correct = user.equals(q.answer);
            long now = clock.getAsLong();
            repo.inTransaction(() -> {
                q.status = QuestionStatus.DONE;
                q.lastUserAnswer = user;
                q.isCorrect = correct;
                q.answeredAt = now;
                repo.updateQuestionAnswerState(q);

                AnswerRecord rec = new AnswerRecord();
                rec.bankId = bankId;
                rec.questionId = questionId;
                rec.mode = mode;
                rec.userAnswer = user;
                rec.isCorrect = correct;
                rec.answeredAt = now;
                repo.insertAnswerRecord(rec);

                Optional<WrongQuestion> existing = repo.findWrongByQuestion(questionId);
                if (!correct) {
                    WrongQuestion w = existing.orElseGet(WrongQuestion::new);
                    w.bankId = bankId;
                    w.chapterId = q.chapterId;
                    w.questionId = questionId;
                    w.wrongCount++;
                    w.lastWrongAt = now;
                    w.lastUserAnswer = user;
                    w.resolved = false;
                    repo.saveWrong(w);
                } else if (existing.isPresent() && !existing.get().resolved) {
                    WrongQuestion w = existing.get();
                    w.resolved = true;
                    repo.saveWrong(w);
                }
                return null;
            });
            // next: same chapter first, then the rest of the bank
            NextQuestion next = buildNext(bankId, q.chapterId);
            if (next.question() == null) {
                next = buildNext(bankId, null);
            }
            return Result.ok(new SubmitResult(true, correct, user, q.answer, q.explanation, next));
        });
    }

    // ------------------------------------------------------------------ wrong book

    /** Unresolved wrong questions (with answers and explanations), in chapter/question order. */
    public Result<List<WrongQuestionView>> listWrongQuestions(long bankId, Collection<Long> chapterIds) {
        return listWrongQuestions(bankId, chapterIds, false);
    }

    public Result<List<WrongQuestionView>> listWrongQuestions(long bankId, Collection<Long> chapterIds,
                                                              boolean includeResolved) {
        return guard(() -> {
            Result<Set<Long>> ids = checkChapters(bankId, chapterIds, true);
            if (!ids.success) {
                return Result.fail(ids.code, ids.message);
            }
            return Result.ok(wrongViews(bankId, ids.data, includeResolved));
        });
    }

    /**
     * Sets the questions of unresolved wrong records (in the chapters; empty = all) back to UNDONE.
     * Wrong records, answer history and all other questions stay untouched.
     * @return number of questions reset
     */
    public Result<Integer> resetWrongQuestionsToUndone(long bankId, Collection<Long> chapterIds) {
        return guard(() -> {
            Result<Set<Long>> ids = checkChapters(bankId, chapterIds, true);
            if (!ids.success) {
                return Result.fail(ids.code, ids.message);
            }
            List<Long> qids = new ArrayList<>();
            for (WrongQuestion w : repo.listWrong(bankId, ids.data, false)) {
                qids.add(w.questionId);
            }
            if (qids.isEmpty()) {
                return Result.ok(0);
            }
            return Result.ok(repo.inTransaction(() -> repo.resetQuestions(qids)));
        });
    }

    /** Sets every question in the given chapters (must not be empty) back to UNDONE. */
    public Result<Integer> resetChapterQuestionsToUndone(long bankId, Collection<Long> chapterIds) {
        return guard(() -> {
            Result<Set<Long>> ids = checkChapters(bankId, chapterIds, false);
            if (!ids.success) {
                return Result.fail(ids.code, ids.message);
            }
            List<Long> qids = new ArrayList<>();
            for (Question q : repo.listQuestions(bankId, ids.data)) {
                qids.add(q.id);
            }
            if (qids.isEmpty()) {
                return Result.ok(0);
            }
            return Result.ok(repo.inTransaction(() -> repo.resetQuestions(qids)));
        });
    }

    /**
     * Writes unresolved wrong questions of the chapters (empty = all) as a .docx that can be
     * re-imported. Does not close {@code out}. @return number of exported questions.
     */
    public Result<Integer> exportWrongQuestions(long bankId, Collection<Long> chapterIds, OutputStream out) {
        return guard(() -> {
            if (out == null) {
                return Result.fail("INVALID_ARGUMENT", "输出流为空");
            }
            Result<Set<Long>> ids = checkChapters(bankId, chapterIds, true);
            if (!ids.success) {
                return Result.fail(ids.code, ids.message);
            }
            List<WrongQuestionView> views = wrongViews(bankId, ids.data, false);
            return writeExport(views, out);
        });
    }

    /** Same as {@link #exportWrongQuestions} but limited to the given question ids (unresolved wrong only). */
    public Result<Integer> exportWrongQuestionsByIds(long bankId, Collection<Long> questionIds, OutputStream out) {
        return guard(() -> {
            if (out == null) {
                return Result.fail("INVALID_ARGUMENT", "输出流为空");
            }
            Result<Set<Long>> chk = checkChapters(bankId, null, true);
            if (!chk.success) {
                return Result.fail(chk.code, chk.message);
            }
            return writeExport(wrongViewsByIds(bankId, questionIds), out);
        });
    }

    private Result<Integer> writeExport(List<WrongQuestionView> views, OutputStream out) {
        if (views.isEmpty()) {
            return Result.fail("NO_WRONG_QUESTIONS", "选中范围内没有错题");
        }
        Map<Long, List<ParsedBank.Question>> byChapter = new LinkedHashMap<>();
        Map<Long, String> titles = new HashMap<>();
        for (WrongQuestionView v : views) {
            Question q = v.question();
            byChapter.computeIfAbsent(q.chapterId, k -> new ArrayList<>())
                    .add(new ParsedBank.Question(q.orderNo, q.stem, q.options, q.answer, q.explanation,
                            v.record().lastUserAnswer));
            titles.put(q.chapterId, v.chapterTitle());
        }
        List<ParsedBank.Chapter> chapters = new ArrayList<>();
        int order = 1;
        for (Map.Entry<Long, List<ParsedBank.Question>> e : byChapter.entrySet()) {
            chapters.add(new ParsedBank.Chapter(titles.get(e.getKey()), order++, e.getValue()));
        }
        try {
            writer.write(chapters, out);
        } catch (IOException e) {
            return Result.fail("IO_ERROR", "写入失败: " + e.getMessage());
        }
        return Result.ok(views.size());
    }

    private List<WrongQuestionView> wrongViewsByIds(long bankId, Collection<Long> questionIds) {
        Set<Long> wanted = questionIds == null ? Set.of() : new LinkedHashSet<>(questionIds);
        List<WrongQuestionView> out = new ArrayList<>();
        for (WrongQuestionView v : wrongViews(bankId, new LinkedHashSet<>(), false)) {
            if (wanted.contains(v.question().id)) {
                out.add(v);
            }
        }
        return out;
    }

    /** Marks the given unresolved wrong questions as resolved (cleared from the wrong book). */
    public Result<Integer> clearWrongQuestionsByIds(long bankId, Collection<Long> questionIds) {
        return guard(() -> {
            if (repo.findBank(bankId).isEmpty()) {
                return notFound("题库", bankId);
            }
            List<WrongQuestionView> views = wrongViewsByIds(bankId, questionIds);
            if (views.isEmpty()) {
                return Result.ok(0);
            }
            return Result.ok(repo.inTransaction(() -> {
                for (WrongQuestionView v : views) {
                    WrongQuestion w = v.record();
                    w.resolved = true;
                    repo.saveWrong(w);
                }
                return views.size();
            }));
        });
    }

    // ------------------------------------------------------------------ browsing / management

    /** Chapter preview rows (number, stem, status) in question order. No answers. */
    public Result<List<Dto.QuestionBrief>> listChapterQuestions(long bankId, long chapterId) {
        return guard(() -> {
            Result<Void> scope = checkScope(bankId, chapterId);
            if (!scope.success) {
                return Result.fail(scope.code, scope.message);
            }
            List<Dto.QuestionBrief> list = new ArrayList<>();
            for (Question q : repo.listQuestions(bankId, List.of(chapterId))) {
                list.add(new Dto.QuestionBrief(q.id, q.orderNo, q.stem, q.status,
                        q.status == QuestionStatus.DONE ? q.isCorrect : null));
            }
            return Result.ok(list);
        });
    }

    /**
     * A specific question. UNDONE: question only. DONE: also result, correct answer and explanation.
     */
    public Result<Dto.QuestionDetail> getQuestionDetail(long bankId, long questionId) {
        return guard(() -> {
            Optional<Question> found = repo.findQuestion(questionId);
            if (found.isEmpty() || found.get().bankId != bankId) {
                return notFound("题目", questionId);
            }
            Question q = found.get();
            String title = "";
            for (Chapter c : repo.listChapters(bankId)) {
                if (c.id == q.chapterId) {
                    title = c.title;
                }
            }
            QuestionView v = view(q, title);
            if (q.status == QuestionStatus.DONE) {
                return Result.ok(new Dto.QuestionDetail(v, q.status, q.lastUserAnswer, q.isCorrect, q.answer,
                        q.explanation));
            }
            return Result.ok(new Dto.QuestionDetail(v, q.status, null, null, null, null));
        });
    }

    /** bankId == null: all banks. correct = DONE questions whose last answer was right; wrong = wrong book size. */
    public Result<Dto.Stats> getStats(Long bankId) {
        return guard(() -> {
            int total = 0, done = 0, correct = 0, wrong = 0;
            for (Bank b : repo.listBanks()) {
                if (bankId != null && b.id != bankId) {
                    continue;
                }
                for (Question q : repo.listQuestions(b.id, null)) {
                    total++;
                    if (q.status == QuestionStatus.DONE) {
                        done++;
                        if (Boolean.TRUE.equals(q.isCorrect)) {
                            correct++;
                        }
                    }
                }
                wrong += repo.countWrong(b.id, null, false);
            }
            return Result.ok(new Dto.Stats(total, done, correct, wrong));
        });
    }

    /**
     * Memorize mode: returns the question along with its correct answer and explanation WITHOUT
     * changing the question's UNDONE/DONE status, history, or wrong book.
     */
    public Result<Dto.QuestionDetail> getQuestionForMemorize(long bankId, long questionId) {
        return guard(() -> {
            Optional<Question> found = repo.findQuestion(questionId);
            if (found.isEmpty() || found.get().bankId != bankId) {
                return notFound("题目", questionId);
            }
            Question q = found.get();
            String title = "";
            for (Chapter c : repo.listChapters(bankId)) {
                if (c.id == q.chapterId) {
                    title = c.title;
                }
            }
            return Result.ok(new Dto.QuestionDetail(view(q, title), q.status, q.lastUserAnswer,
                    q.status == QuestionStatus.DONE ? q.isCorrect : null, q.answer, q.explanation));
        });
    }

    // ------------------------------------------------------------------ progress record code sync

    /** Exports progress (done/undone states, answers, wrong book) as a SHA-256 verified record code. */
    public Result<String> exportProgressCode(long bankId) {
        return guard(() -> {
            if (repo.findBank(bankId).isEmpty()) {
                return notFound("题库", bankId);
            }
            Map<Long, String> chapterTitles = new HashMap<>();
            for (Chapter c : repo.listChapters(bankId)) {
                chapterTitles.put(c.id, c.title);
            }
            Map<Long, WrongQuestion> wrongByQ = new HashMap<>();
            for (WrongQuestion w : repo.listWrong(bankId, null, true)) {
                wrongByQ.put(w.questionId, w);
            }
            List<String> allHashes = new ArrayList<>();
            List<app.quiz.core.sync.ProgressSyncCodec.Entry> entries = new ArrayList<>();
            for (Question q : repo.listQuestions(bankId, null)) {
                String chTitle = chapterTitles.getOrDefault(q.chapterId, "");
                String qh = app.quiz.core.sync.ProgressSyncCodec.questionHash(chTitle, q.orderNo, q.stem);
                allHashes.add(qh);
                WrongQuestion w = wrongByQ.get(q.id);
                if (q.status == QuestionStatus.DONE || q.lastUserAnswer != null || w != null) {
                    entries.add(new app.quiz.core.sync.ProgressSyncCodec.Entry(
                            qh,
                            q.status == QuestionStatus.DONE,
                            q.lastUserAnswer,
                            q.isCorrect,
                            q.answeredAt == null ? 0L : q.answeredAt,
                            w == null ? 0 : w.wrongCount,
                            w == null ? 0L : w.lastWrongAt,
                            w == null ? null : w.lastUserAnswer,
                            w != null && w.resolved));
                }
            }
            String bHash = app.quiz.core.sync.ProgressSyncCodec.bankHash(allHashes);
            return Result.ok(app.quiz.core.sync.ProgressSyncCodec.encode(bHash, entries));
        });
    }

    /** Imports and verifies a SHA-256 progress record code into the given bank. */
    public Result<Dto.SyncResult> importProgressCode(long bankId, String code) {
        return guard(() -> {
            if (repo.findBank(bankId).isEmpty()) {
                return notFound("题库", bankId);
            }
            app.quiz.core.sync.ProgressSyncCodec.Decoded decoded;
            try {
                decoded = app.quiz.core.sync.ProgressSyncCodec.decode(code);
            } catch (IllegalArgumentException e) {
                return Result.fail("INVALID_CODE", e.getMessage());
            }
            Map<Long, String> chapterTitles = new HashMap<>();
            for (Chapter c : repo.listChapters(bankId)) {
                chapterTitles.put(c.id, c.title);
            }
            Map<String, Question> byHash = new HashMap<>();
            List<String> allHashes = new ArrayList<>();
            for (Question q : repo.listQuestions(bankId, null)) {
                String chTitle = chapterTitles.getOrDefault(q.chapterId, "");
                String qh = app.quiz.core.sync.ProgressSyncCodec.questionHash(chTitle, q.orderNo, q.stem);
                byHash.put(qh, q);
                allHashes.add(qh);
            }
            boolean bankMatched = app.quiz.core.sync.ProgressSyncCodec.bankHash(allHashes)
                    .equals(decoded.bankHash());
            int[] counts = new int[3]; // matched, updated, wrongSynced
            repo.inTransaction(() -> {
                for (app.quiz.core.sync.ProgressSyncCodec.Entry e : decoded.entries()) {
                    Question q = byHash.get(e.qHash());
                    if (q == null) {
                        continue;
                    }
                    counts[0]++;
                    q.status = e.done() ? QuestionStatus.DONE : QuestionStatus.UNDONE;
                    q.lastUserAnswer = e.lastUserAnswer();
                    q.isCorrect = e.isCorrect();
                    q.answeredAt = e.answeredAt() == 0L ? null : e.answeredAt();
                    repo.updateQuestionAnswerState(q);
                    counts[1]++;

                    if (e.wrongCount() > 0) {
                        WrongQuestion w = repo.findWrongByQuestion(q.id).orElseGet(WrongQuestion::new);
                        w.bankId = bankId;
                        w.chapterId = q.chapterId;
                        w.questionId = q.id;
                        w.wrongCount = Math.max(w.wrongCount, e.wrongCount());
                        w.lastWrongAt = Math.max(w.lastWrongAt, e.lastWrongAt());
                        w.lastUserAnswer = e.wrongLastUserAnswer() != null
                                ? e.wrongLastUserAnswer() : e.lastUserAnswer();
                        w.resolved = e.resolved();
                        repo.saveWrong(w);
                        counts[2]++;
                    }
                }
                return null;
            });
            int unmatched = decoded.entries().size() - counts[0];
            return Result.ok(new Dto.SyncResult(decoded.entries().size(), counts[0], counts[1],
                    counts[2], unmatched, bankMatched));
        });
    }

    /**
     * Marks unresolved wrong records in the given chapters (empty = all) as resolved, clearing them
     * from the active wrong book without deleting answer history or changing question status.
     */
    public Result<Integer> clearWrongQuestions(long bankId, Collection<Long> chapterIds) {
        return guard(() -> {
            Result<Set<Long>> ids = checkChapters(bankId, chapterIds, true);
            if (!ids.success) {
                return Result.fail(ids.code, ids.message);
            }
            List<WrongQuestion> list = repo.listWrong(bankId, ids.data, false);
            if (list.isEmpty()) {
                return Result.ok(0);
            }
            return Result.ok(repo.inTransaction(() -> {
                for (WrongQuestion w : list) {
                    w.resolved = true;
                    repo.saveWrong(w);
                }
                return list.size();
            }));
        });
    }

    /** Sets a single question back to UNDONE without deleting history or wrong records. */
    public Result<Integer> resetSingleQuestion(long bankId, long questionId) {
        return guard(() -> {
            Optional<Question> found = repo.findQuestion(questionId);
            if (found.isEmpty() || found.get().bankId != bankId) {
                return notFound("题目", questionId);
            }
            return Result.ok(repo.inTransaction(() -> repo.resetQuestions(List.of(questionId))));
        });
    }

    public Result<Void> deleteBank(long bankId) {
        return guard(() -> {
            if (repo.findBank(bankId).isEmpty()) {
                return notFound("题库", bankId);
            }
            repo.inTransaction(() -> {
                repo.deleteBank(bankId);
                return null;
            });
            return Result.ok(null);
        });
    }

    // ------------------------------------------------------------------ helpers

    private NextQuestion buildNext(long bankId, Long chapterId) {
        int total = repo.countQuestions(bankId, chapterId, null);
        int done = repo.countQuestions(bankId, chapterId, QuestionStatus.DONE);
        Progress progress = new Progress(total, done, total - done);
        Optional<Question> q = repo.findNextUndone(bankId, chapterId);
        if (q.isEmpty()) {
            return new NextQuestion(null, progress);
        }
        String title = "";
        for (Chapter c : repo.listChapters(bankId)) {
            if (c.id == q.get().chapterId) {
                title = c.title;
            }
        }
        return new NextQuestion(view(q.get(), title), progress);
    }

    private static QuestionView view(Question q, String chapterTitle) {
        return new QuestionView(q.id, q.bankId, q.chapterId, chapterTitle, q.orderNo, q.stem,
                Collections.unmodifiableMap(new LinkedHashMap<>(q.options)), q.answer.length() > 1);
    }

    private List<WrongQuestionView> wrongViews(long bankId, Set<Long> chapterIds, boolean includeResolved) {
        Map<Long, Chapter> chapters = new HashMap<>();
        for (Chapter c : repo.listChapters(bankId)) {
            chapters.put(c.id, c);
        }
        List<WrongQuestionView> views = new ArrayList<>();
        for (WrongQuestion w : repo.listWrong(bankId, chapterIds, includeResolved)) {
            repo.findQuestion(w.questionId).ifPresent(q -> {
                Chapter c = chapters.get(q.chapterId);
                views.add(new WrongQuestionView(w, q, c == null ? "" : c.title));
            });
        }
        views.sort(Comparator
                .comparingInt((WrongQuestionView v) -> {
                    Chapter c = chapters.get(v.question().chapterId);
                    return c == null ? 0 : c.orderNo;
                })
                .thenComparingInt(v -> v.question().orderNo));
        return views;
    }

    private Result<Void> checkScope(long bankId, Long chapterId) {
        if (repo.findBank(bankId).isEmpty()) {
            return notFound("题库", bankId);
        }
        if (chapterId != null) {
            boolean found = false;
            for (Chapter c : repo.listChapters(bankId)) {
                found |= c.id == chapterId;
            }
            if (!found) {
                return notFound("章节", chapterId);
            }
        }
        return Result.ok(null);
    }

    /** Validates that the bank exists and every chapter id belongs to it. */
    private Result<Set<Long>> checkChapters(long bankId, Collection<Long> chapterIds, boolean emptyMeansAll) {
        if (repo.findBank(bankId).isEmpty()) {
            return notFound("题库", bankId);
        }
        Set<Long> ids = chapterIds == null ? new LinkedHashSet<>() : new LinkedHashSet<>(chapterIds);
        if (ids.isEmpty()) {
            if (!emptyMeansAll) {
                return Result.fail("INVALID_ARGUMENT", "chapterIds 不能为空");
            }
            return Result.ok(ids);
        }
        Set<Long> valid = new LinkedHashSet<>();
        for (Chapter c : repo.listChapters(bankId)) {
            valid.add(c.id);
        }
        for (Long id : ids) {
            if (!valid.contains(id)) {
                return notFound("章节", id == null ? -1 : id);
            }
        }
        return Result.ok(ids);
    }

    private static <T> Result<T> notFound(String what, long id) {
        return Result.fail("NOT_FOUND", what + "不存在: " + id);
    }

    private static <T> Result<T> guard(Supplier<Result<T>> body) {
        try {
            return body.get();
        } catch (RuntimeException e) {
            return Result.fail("INTERNAL_ERROR", e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }
}
