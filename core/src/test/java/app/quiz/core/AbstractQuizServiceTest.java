package app.quiz.core;

import app.quiz.core.model.AnswerMode;
import app.quiz.core.model.Chapter;
import app.quiz.core.model.Question;
import app.quiz.core.model.QuestionStatus;
import app.quiz.core.repo.QuizRepository;
import app.quiz.core.service.Dto.ChapterInfo;
import app.quiz.core.service.Dto.ImportResult;
import app.quiz.core.service.Dto.NextQuestion;
import app.quiz.core.service.Dto.QuestionView;
import app.quiz.core.service.Dto.SubmitResult;
import app.quiz.core.service.Dto.WrongQuestionView;
import app.quiz.core.service.QuizService;
import app.quiz.core.service.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Behavioural tests of the service. Run against any repository: subclass and supply it
 * (core: in-memory, desktop: SQLite).
 */
public abstract class AbstractQuizServiceTest {

    protected abstract QuizRepository newRepository();

    protected QuizRepository repo;
    protected QuizService service;
    protected long bankId;
    protected List<ChapterInfo> chapters;
    private final AtomicLong clock = new AtomicLong(1_000);

    @BeforeEach
    void setUp() {
        repo = newRepository();
        service = new QuizService(repo, new app.quiz.core.parser.DocxBankParser(), clock::incrementAndGet);
        bankId = importSample("示例题库");
        chapters = service.listChapters(bankId).data;
    }

    private long importSample(String name) {
        Result<ImportResult> r = service.importBank(name, new ByteArrayInputStream(TestDocx.sampleDocx()));
        assertTrue(r.success, r.toString());
        assertEquals(9, r.data.questionCount());
        assertEquals(0, r.data.failedCount());
        return r.data.bankId();
    }

    @Test
    void emptyExplanationIsOptionalAndOnlyDisplayedWhenRevealed() {
        byte[] doc = TestDocx.build(List.of("一、章节", "1. 题干", "A.甲", "B.乙", "答案：A", "解析：  "));
        var result = service.importBank("空解析", new ByteArrayInputStream(doc));
        assertTrue(result.success, result.toString());
        assertEquals(0, result.data.failedCount());
        long bank = result.data.bankId();
        long id = service.getNextUndoneQuestion(bank, null).data.question().id();
        assertNull(service.getQuestionDetail(bank, id).data.explanation());
        assertEquals("无", service.getQuestionForMemorize(bank, id).data.explanation());
        assertEquals("无", service.submitAnswer(bank, id, "A", AnswerMode.QUICK, false).data.explanation());
        assertEquals("无", service.getQuestionDetail(bank, id).data.explanation());
        assertEquals("", repo.findQuestion(id).orElseThrow().explanation);
    }

    private long ch(int i) {
        return chapters.get(i).chapter().id;
    }

    /** Answers the next question of the bank (quick mode) correctly or wrongly. */
    private QuestionView answerNext(Long chapterId, boolean correct) {
        QuestionView v = service.getNextUndoneQuestion(bankId, chapterId).data.question();
        assertNotNull(v);
        Question full = repo.findQuestion(v.id()).orElseThrow();
        String ans = correct ? full.answer : wrongAnswerFor(full);
        Result<SubmitResult> r = service.submitAnswer(bankId, v.id(), ans, AnswerMode.QUICK, false);
        assertTrue(r.success, r.toString());
        assertEquals(correct, r.data.isCorrect());
        return v;
    }

    private static String wrongAnswerFor(Question q) {
        for (String k : q.options.keySet()) {
            if (!k.equals(q.answer)) {
                return k;
            }
        }
        throw new IllegalStateException();
    }

    private int statusCount(QuestionStatus s) {
        return repo.countQuestions(bankId, null, s);
    }

    // ------------------------------------------------------------------ import / listing

    @Test
    void importStoresBankChaptersAndStats() {
        assertEquals(1, service.listBanks().data.size());
        assertEquals("示例题库", service.listBanks().data.get(0).name);
        assertEquals(9, service.listBanks().data.get(0).questionCount);
        assertEquals(3, chapters.size());
        for (ChapterInfo c : chapters) {
            assertEquals(3, c.totalCount());
            assertEquals(3, c.undoneCount());
            assertEquals(0, c.wrongCount());
        }
        Question q = repo.listQuestions(bankId, List.of(ch(0))).get(1);
        assertEquals("ABD", q.answer);
        assertEquals(4, q.options.size());
        assertFalse(service.importBank("  ", new ByteArrayInputStream(new byte[0])).success);
        Result<ImportResult> bad = service.importBank("x", new ByteArrayInputStream("not a zip".getBytes()));
        assertFalse(bad.success);
        assertEquals("INVALID_DOCX", bad.code);
    }

    // ------------------------------------------------------------------ fetching

    @Test
    void nextQuestionIsOrderedAndNeverLeaksAnswerOrExplanation() {
        for (RecordComponent c : QuestionView.class.getRecordComponents()) {
            String n = c.getName().toLowerCase();
            assertFalse(n.contains("answer") || n.contains("explanation") || n.contains("correct"), n);
        }
        NextQuestion n = service.getNextUndoneQuestion(bankId, null).data;
        assertEquals(1, n.question().orderNo());
        assertEquals("一、计算机基础", n.question().chapterTitle());
        assertEquals(9, n.progress().total());
        assertEquals(0, n.progress().done());
        assertFalse(n.question().multiple());
        assertFalse(n.question().toString().contains("中央处理器 即"));
        assertFalse(n.question().toString().contains("Central Processing"));

        // chapter scoped
        NextQuestion c2 = service.getNextUndoneQuestion(bankId, ch(1)).data;
        assertEquals("二、网络基础", c2.question().chapterTitle());
        assertEquals(3, c2.progress().total());

        // order follows chapter then question number
        List<String> seen = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            QuestionView v = answerNext(null, true);
            seen.add(v.chapterTitle().substring(0, 1) + v.orderNo());
        }
        assertEquals(List.of("一1", "一2", "一3", "二1", "二2", "二3", "三1", "三2", "三3"), seen);
        NextQuestion done = service.getNextUndoneQuestion(bankId, null).data;
        assertNull(done.question());
        assertEquals(9, done.progress().done());
    }

    @Test
    void multipleChoiceIsFlagged() {
        answerNext(null, true);
        assertTrue(service.getNextUndoneQuestion(bankId, null).data.question().multiple());
    }

    @Test
    void unknownBankOrChapterFails() {
        assertEquals("NOT_FOUND", service.getNextUndoneQuestion(999, null).code);
        assertEquals("NOT_FOUND", service.getNextUndoneQuestion(bankId, 999999L).code);
        assertEquals("NOT_FOUND", service.listChapters(999).code);
    }

    // ------------------------------------------------------------------ answering

    @Test
    void practiceModeOnlyGradesWhenConfirmed() {
        QuestionView v = service.getNextUndoneQuestion(bankId, null).data.question();
        Result<SubmitResult> saved = service.submitAnswer(bankId, v.id(), "B", AnswerMode.PRACTICE, false);
        assertTrue(saved.success);
        assertFalse(saved.data.graded());
        assertNull(saved.data.isCorrect());
        assertNull(saved.data.correctAnswer());
        assertNull(saved.data.explanation());
        Question q = repo.findQuestion(v.id()).orElseThrow();
        assertEquals(QuestionStatus.UNDONE, q.status);
        assertEquals("B", q.lastUserAnswer);
        assertEquals(0, repo.countWrong(bankId, null, false));
        assertEquals(v.id(), service.getNextUndoneQuestion(bankId, null).data.question().id()); // still pending

        Result<SubmitResult> graded = service.submitAnswer(bankId, v.id(), "A", AnswerMode.PRACTICE, true);
        assertTrue(graded.data.graded());
        assertTrue(graded.data.isCorrect());
        assertEquals("A", graded.data.correctAnswer());
        assertTrue(graded.data.explanation().contains("中央处理器"));
        assertNotNull(graded.data.next().question());
        assertNotEquals(v.id(), graded.data.next().question().id());
        assertEquals(QuestionStatus.DONE, repo.findQuestion(v.id()).orElseThrow().status);
    }

    private static void assertNotEquals(long a, long b) {
        assertTrue(a != b);
    }

    @Test
    void quickModeGradesImmediatelyAndIgnoresConfirm() {
        QuestionView v = service.getNextUndoneQuestion(bankId, null).data.question();
        Result<SubmitResult> r = service.submitAnswer(bankId, v.id(), "C", AnswerMode.QUICK, false);
        assertTrue(r.data.graded());
        assertFalse(r.data.isCorrect());
        assertEquals("A", r.data.correctAnswer());
        assertNotNull(r.data.explanation());
        assertEquals(1, repo.countWrong(bankId, null, false));
    }

    @Test
    void multiSelectMatchesExactlyAfterSorting() {
        answerNext(null, true); // 1-1
        QuestionView multi = service.getNextUndoneQuestion(bankId, null).data.question(); // ABD
        assertFalse(service.submitAnswer(bankId, multi.id(), "AB", AnswerMode.QUICK, false).data.isCorrect());

        QuestionView multi2 = service.getNextUndoneQuestion(bankId, ch(1)).data.question(); // 2-1 B
        answerOne(multi2, "B");
        QuestionView m3 = service.getNextUndoneQuestion(bankId, ch(1)).data.question(); // 2-2 ABC
        assertTrue(service.submitAnswer(bankId, m3.id(), "c,B a", AnswerMode.QUICK, false).data.isCorrect());
    }

    private void answerOne(QuestionView v, String a) {
        assertTrue(service.submitAnswer(bankId, v.id(), a, AnswerMode.QUICK, false).data.isCorrect());
    }

    @Test
    void rejectsBadInputAndDoubleSubmit() {
        QuestionView v = service.getNextUndoneQuestion(bankId, null).data.question();
        assertEquals("INVALID_ANSWER", service.submitAnswer(bankId, v.id(), "", AnswerMode.QUICK, false).code);
        assertEquals("INVALID_ANSWER", service.submitAnswer(bankId, v.id(), "Z", AnswerMode.QUICK, false).code);
        assertEquals("NOT_FOUND", service.submitAnswer(bankId + 1, v.id(), "A", AnswerMode.QUICK, false).code);
        assertTrue(service.submitAnswer(bankId, v.id(), "A", AnswerMode.QUICK, false).success);
        assertEquals("ALREADY_DONE", service.submitAnswer(bankId, v.id(), "A", AnswerMode.QUICK, false).code);
    }

    // ------------------------------------------------------------------ wrong book

    @Test
    void wrongAnswersEnterWrongBookWithPerChapterCounts() {
        answerNext(ch(0), false);
        answerNext(ch(0), true);
        answerNext(ch(1), false);
        answerNext(ch(1), false);

        List<ChapterInfo> list = service.listChapters(bankId).data;
        assertEquals(1, list.get(0).wrongCount());
        assertEquals(2, list.get(1).wrongCount());
        assertEquals(0, list.get(2).wrongCount());
        assertEquals(2, list.get(0).doneCount());
        assertEquals(1, list.get(0).undoneCount());

        List<WrongQuestionView> all = service.listWrongQuestions(bankId, null).data;
        assertEquals(3, all.size());
        assertEquals(1, all.get(0).question().orderNo);
        assertNotNull(all.get(0).question().explanation);
        assertEquals(2, service.listWrongQuestions(bankId, List.of(ch(1))).data.size());
        assertEquals(1, service.listWrongQuestions(bankId, List.of(ch(0), ch(2))).data.size());
    }

    @Test
    void resetSelectedChaptersWrongQuestionsOnly() {
        answerNext(ch(0), false);   // 1-1 wrong
        answerNext(ch(0), true);    // 1-2 right
        answerNext(ch(1), false);   // 2-1 wrong
        answerNext(ch(2), false);   // 3-1 wrong
        assertEquals(4, statusCount(QuestionStatus.DONE));

        Result<Integer> r = service.resetWrongQuestionsToUndone(bankId, List.of(ch(0), ch(1)));
        assertEquals(2, r.data);
        assertEquals(2, statusCount(QuestionStatus.DONE)); // 1-2 (right) and 3-1 (wrong, not selected) still DONE
        List<Question> c0 = repo.listQuestions(bankId, List.of(ch(0)));
        assertEquals(QuestionStatus.UNDONE, c0.get(0).status);
        assertEquals(QuestionStatus.DONE, c0.get(1).status);
        assertEquals(QuestionStatus.DONE, repo.listQuestions(bankId, List.of(ch(2))).get(0).status);
        // clear wrong questions in selected chapter only
        assertEquals(1, service.clearWrongQuestions(bankId, List.of(ch(0))).data);
        assertEquals(2, repo.countWrong(bankId, null, false)); // ch(1) and ch(2) remain
        assertEquals(3, repo.countWrong(bankId, null, true));  // record preserved as resolved
        assertEquals(1, repo.listAnswerRecords(c0.get(0).id).size());
        // reset question is served again first
        assertEquals(c0.get(0).id, service.getNextUndoneQuestion(bankId, null).data.question().id());
    }

    @Test
    void resetAllWrongLeavesCorrectDoneQuestionsUntouched() {
        answerNext(null, true);
        answerNext(null, false);
        answerNext(null, true);
        answerNext(null, false);
        assertEquals(4, statusCount(QuestionStatus.DONE));
        assertEquals(2, service.resetWrongQuestionsToUndone(bankId, null).data);
        assertEquals(2, statusCount(QuestionStatus.DONE));
        for (Question q : repo.listQuestions(bankId, null)) {
            if (q.status == QuestionStatus.DONE) {
                assertTrue(q.isCorrect);
            }
        }
        assertEquals(0, service.resetWrongQuestionsToUndone(bankId, List.of(ch(2))).data);
    }

    @Test
    void redoingWrongQuestionAccumulatesCountOrResolves() {
        QuestionView v = answerNext(null, false);                 // wrong #1
        service.resetWrongQuestionsToUndone(bankId, null);
        assertEquals(v.id(), service.getNextUndoneQuestion(bankId, null).data.question().id());
        answerNextSame(v, false);                                 // wrong #2
        assertEquals(2, repo.findWrongByQuestion(v.id()).orElseThrow().wrongCount);

        service.resetWrongQuestionsToUndone(bankId, null);
        answerNextSame(v, true);                                  // now right
        var w = repo.findWrongByQuestion(v.id()).orElseThrow();
        assertTrue(w.resolved);                                   // record kept, marked resolved
        assertEquals(2, w.wrongCount);
        assertEquals(0, service.listWrongQuestions(bankId, null).data.size());
        assertEquals(1, service.listWrongQuestions(bankId, null, true).data.size());
        assertEquals(0, service.listChapters(bankId).data.get(0).wrongCount());
        assertEquals(3, repo.listAnswerRecords(v.id()).size());   // full history retained
        assertEquals(0, service.resetWrongQuestionsToUndone(bankId, null).data); // resolved ones not reset
    }

    private void answerNextSame(QuestionView v, boolean correct) {
        Question q = repo.findQuestion(v.id()).orElseThrow();
        Result<SubmitResult> r = service.submitAnswer(bankId, v.id(), correct ? q.answer : wrongAnswerFor(q),
                AnswerMode.QUICK, false);
        assertEquals(correct, r.data.isCorrect());
    }

    @Test
    void resetChapterQuestionsAffectsOnlySelectedChapters() {
        for (int i = 0; i < 9; i++) {
            answerNext(null, true);
        }
        assertEquals("INVALID_ARGUMENT", service.resetChapterQuestionsToUndone(bankId, List.of()).code);
        assertEquals(6, service.resetChapterQuestionsToUndone(bankId, List.of(ch(0), ch(2))).data);
        assertEquals(3, statusCount(QuestionStatus.DONE));
        assertEquals(3, repo.listQuestions(bankId, List.of(ch(1))).stream()
                .filter(q -> q.status == QuestionStatus.DONE).count());
        assertEquals(9, repo.listQuestions(bankId, null).stream().filter(q -> q.answeredAt != null).count());
    }

    // ------------------------------------------------------------------ export

    @Test
    void exportedWrongQuestionsCanBeReimported() throws Exception {
        for (int i = 0; i < 9; i++) {
            answerNext(null, i % 3 != 1); // question #2 of every chapter is wrong
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Result<Integer> ex = service.exportWrongQuestions(bankId, List.of(ch(0), ch(2)), out);
        assertTrue(ex.success, ex.toString());
        assertEquals(2, ex.data);

        Result<ImportResult> re = service.importBank("错题本", new ByteArrayInputStream(out.toByteArray()));
        assertTrue(re.success, re.toString());
        assertEquals(2, re.data.questionCount());
        assertEquals(0, re.data.failedCount());
        long newBank = re.data.bankId();
        List<ChapterInfo> nc = service.listChapters(newBank).data;
        assertEquals(2, nc.size());
        assertEquals("一、计算机基础", nc.get(0).chapter().title);
        assertEquals("三、数据库", nc.get(1).chapter().title);

        List<Question> orig = new ArrayList<>(repo.listQuestions(bankId, List.of(ch(0), ch(2))));
        orig.removeIf(q -> q.orderNo != 2);
        List<Question> back = repo.listQuestions(newBank, null);
        assertEquals(orig.size(), back.size());
        for (int i = 0; i < orig.size(); i++) {
            Question a = orig.get(i);
            Question b = back.get(i);
            assertEquals(a.orderNo, b.orderNo);
            assertEquals(a.stem, b.stem);
            assertEquals(a.options, b.options);
            assertEquals(a.answer, b.answer);
            assertEquals(a.explanation, b.explanation);
            assertEquals(QuestionStatus.UNDONE, b.status);
        }
        // everything wrong exported when no chapter selected
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        assertEquals(3, service.exportWrongQuestions(bankId, null, all).data);
    }

    @Test
    void exportWithoutWrongQuestionsFails() {
        Result<Integer> r = service.exportWrongQuestions(bankId, null, new ByteArrayOutputStream());
        assertFalse(r.success);
        assertEquals("NO_WRONG_QUESTIONS", r.code);
    }

    @Test
    void previewDetailStatsAndDelete() {
        var brief = service.listChapterQuestions(bankId, ch(0)).data;
        assertEquals(3, brief.size());
        assertEquals(QuestionStatus.UNDONE, brief.get(0).status());
        assertNull(brief.get(0).isCorrect());

        long id = brief.get(1).id(); // 1-2, ABD
        var undone = service.getQuestionDetail(bankId, id).data;
        assertNull(undone.explanation());
        assertNull(undone.correctAnswer());
        assertTrue(service.submitAnswer(bankId, id, "ABD", AnswerMode.QUICK, false).data.isCorrect());
        var done = service.getQuestionDetail(bankId, id).data;
        assertEquals("ABD", done.userAnswer());
        assertTrue(done.isCorrect());
        assertNotNull(done.explanation());

        answerNext(null, false);
        var st = service.getStats(bankId).data;
        assertEquals(9, st.total());
        assertEquals(2, st.done());
        assertEquals(1, st.correct());
        assertEquals(1, st.wrong());
        assertEquals(QuestionStatus.DONE, service.listChapterQuestions(bankId, ch(0)).data.get(1).status());

        assertFalse(service.renameBank(bankId, "   ").success);
        assertTrue(service.renameBank(bankId, "  重命名后的题库  ").success);
        assertEquals("重命名后的题库", service.listBanks().data.get(0).name);

        assertTrue(service.deleteBank(bankId).success);
        assertEquals(0, service.listBanks().data.size());
        assertEquals("NOT_FOUND", service.deleteBank(bankId).code);
        assertEquals("NOT_FOUND", service.renameBank(bankId, "x").code);
    }

    @Test
    void memorizeModeRevealsAnswerWithoutMarkingDone() {
        var brief = service.listChapterQuestions(bankId, ch(0)).data;
        long qid = brief.get(0).id();
        var mem = service.getQuestionForMemorize(bankId, qid).data;
        assertEquals(QuestionStatus.UNDONE, mem.status());
        assertNotNull(mem.correctAnswer());
        assertNotNull(mem.explanation());
        // DB state remains UNDONE, no history, no wrong record
        assertEquals(QuestionStatus.UNDONE, repo.findQuestion(qid).orElseThrow().status);
        assertEquals(0, repo.listAnswerRecords(qid).size());
        assertEquals(0, repo.countWrong(bankId, null, true));
    }

    @Test
    void progressCodeRoundTripSyncAndTamperDetection() {
        answerNext(ch(0), false); // 1-1 wrong
        answerNext(ch(0), true);  // 1-2 right
        answerNext(ch(1), false); // 2-1 wrong

        // Default is compact PQ2:
        Result<String> exportedV2 = service.exportProgressCode(bankId);
        assertTrue(exportedV2.success, exportedV2.toString());
        String codeV2 = exportedV2.data;
        assertTrue(codeV2.startsWith("PQ2:"));

        // Compat cross-version is PQ1:
        Result<String> exportedV1 = service.exportProgressCode(bankId, true);
        assertTrue(exportedV1.success, exportedV1.toString());
        String codeV1 = exportedV1.data;
        assertTrue(codeV1.startsWith("PQ1:"));
        assertTrue(codeV2.length() < codeV1.length(), "PQ2 should be more compact than PQ1");

        // Tamper should fail SHA-256 checksum
        String tampered = codeV2.substring(0, codeV2.length() - 1) + (codeV2.endsWith("a") ? "b" : "a");
        Result<app.quiz.core.service.Dto.SyncResult> bad = service.importProgressCode(bankId, tampered);
        assertFalse(bad.success);
        assertEquals("INVALID_CODE", bad.code);

        // Import PQ2 into an identical bank (different row IDs)
        long bank2 = importSample("同步目标库PQ2");
        Result<app.quiz.core.service.Dto.SyncResult> syncV2 = service.importProgressCode(bank2, codeV2);
        assertTrue(syncV2.success, syncV2.toString());
        assertTrue(syncV2.data.bankHashMatched());
        assertEquals(3, syncV2.data.matchedCount());
        assertEquals(3, syncV2.data.updatedCount());
        assertEquals(2, syncV2.data.wrongSyncedCount());
        assertEquals(0, syncV2.data.unmatchedCount());
        var st2 = service.getStats(bank2).data;
        assertEquals(3, st2.done());
        assertEquals(1, st2.correct());
        assertEquals(2, st2.wrong());

        // Import PQ2 into a different bank -> BANK_MISMATCH; PQ1 -> fuzzy matches!
        byte[] subsetDoc = TestDocx.build(List.of(
                "一、计算机基础",
                "1. 计算机中 CPU 的中文名称是？",
                "A.中央处理器 B.显示器",
                "答案：A",
                "解析：CPU"));
        long bankSubset = service.importBank("子集题库", new ByteArrayInputStream(subsetDoc)).data.bankId();
        assertEquals("BANK_MISMATCH", service.importProgressCode(bankSubset, codeV2).code);
        Result<app.quiz.core.service.Dto.SyncResult> syncV1 = service.importProgressCode(bankSubset, codeV1);
        assertTrue(syncV1.success, syncV1.toString());
        assertFalse(syncV1.data.bankHashMatched());
        assertEquals(1, syncV1.data.matchedCount());
        assertEquals(1, syncV1.data.wrongSyncedCount());
    }

    @Test
    void bankPackageExportAndImportLossless() throws Exception {
        answerNext(ch(0), false); // 1-1 wrong
        answerNext(ch(0), true);  // 1-2 right

        // Export WITH progress
        ByteArrayOutputStream withProg = new ByteArrayOutputStream();
        Result<Integer> ex = service.exportBankPackage(bankId, true, withProg);
        assertTrue(ex.success, ex.toString());
        assertEquals(9, ex.data);

        // Auto-detect import .pqbank
        Result<ImportResult> imp = service.importBankAuto("", new ByteArrayInputStream(withProg.toByteArray()));
        assertTrue(imp.success, imp.toString());
        assertEquals(9, imp.data.questionCount());
        long importedId = imp.data.bankId();
        var st = service.getStats(importedId).data;
        assertEquals(9, st.total());
        assertEquals(2, st.done());
        assertEquals(1, st.correct());
        assertEquals(1, st.wrong());

        // Export WITHOUT progress
        ByteArrayOutputStream clean = new ByteArrayOutputStream();
        assertTrue(service.exportBankPackage(bankId, false, clean).success);
        long cleanId = service.importBankAuto("纯净导出库", new ByteArrayInputStream(clean.toByteArray())).data.bankId();
        var stClean = service.getStats(cleanId).data;
        assertEquals(9, stClean.total());
        assertEquals(0, stClean.done());
        assertEquals(0, stClean.wrong());

        // Tampered .pqbank fails SHA-256
        byte[] corrupted = withProg.toByteArray();
        corrupted[corrupted.length - 1] ^= 0xFF;
        assertEquals("INVALID_PACKAGE",
                service.importBankPackage("bad", new ByteArrayInputStream(corrupted)).code);
    }

    @Test
    void exportedWrongDocxContainsWrongChoiceLineAndReimportsCleanly() throws Exception {
        answerNext(ch(0), false); // 1-1 wrong
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertTrue(service.exportWrongQuestions(bankId, List.of(ch(0)), out).success);
        String xml = app.quiz.core.parser.DocxReader.readDocumentXml(new ByteArrayInputStream(out.toByteArray()));
        assertTrue(xml.contains("错选："), "exported xml should contain 错选：");
        Result<ImportResult> re = service.importBank("错题再导入", new ByteArrayInputStream(out.toByteArray()));
        assertTrue(re.success, re.toString());
        assertEquals(1, re.data.questionCount());
        assertEquals(0, re.data.failedCount());
    }

    @Test
    void wrongBookOperationsByQuestionIds() throws Exception {
        answerNext(ch(0), false); // 1-1
        answerNext(ch(0), false); // 1-2
        answerNext(ch(1), false); // 2-1
        var all = service.listWrongQuestions(bankId, null).data;
        assertEquals(3, all.size());
        long keepId = all.get(0).question().id;
        long pickA = all.get(1).question().id;
        long pickB = all.get(2).question().id;

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertEquals(2, service.exportWrongQuestionsByIds(bankId, List.of(pickA, pickB), out).data);
        Result<ImportResult> re = service.importBank("选中导出", new ByteArrayInputStream(out.toByteArray()));
        assertEquals(2, re.data.questionCount());

        assertEquals(2, service.clearWrongQuestionsByIds(bankId, List.of(pickA, pickB)).data);
        var left = service.listWrongQuestions(bankId, null).data;
        assertEquals(1, left.size());
        assertEquals(keepId, left.get(0).question().id);
        assertEquals("NO_WRONG_QUESTIONS", service.exportWrongQuestionsByIds(bankId, List.of(pickA), new ByteArrayOutputStream()).code);
    }

    @Test
    void chaptersListedInOrderWithTitles() {
        List<Chapter> cs = new ArrayList<>();
        chapters.forEach(c -> cs.add(c.chapter()));
        assertEquals(List.of(1, 2, 3), cs.stream().map(c -> c.orderNo).toList());
    }
}
