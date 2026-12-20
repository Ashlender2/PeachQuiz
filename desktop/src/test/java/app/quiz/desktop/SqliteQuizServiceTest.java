package app.quiz.desktop;

import app.quiz.core.AbstractQuizServiceTest;
import app.quiz.core.model.AnswerMode;
import app.quiz.core.repo.QuizRepository;
import app.quiz.core.service.Dto.ImportResult;
import app.quiz.core.service.QuizService;
import app.quiz.core.service.Result;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The whole service behaviour suite against the real SQLite repository. */
class SqliteQuizServiceTest extends AbstractQuizServiceTest {

    @Override
    protected QuizRepository newRepository() {
        return SqliteQuizRepository.openInMemory();
    }

    @Test
    void sampleDocxFileImportsAndStatePersistsAcrossReopen(@TempDir Path dir) throws Exception {
        Path db = dir.resolve("quiz.db");
        long bankId;
        try (InputStream in = getClass().getResourceAsStream("/sample-bank.docx")) {
            assertNotNull(in, "sample-bank.docx must be on the test classpath");
            try (SqliteQuizRepository repo = SqliteQuizRepository.open(db)) {
                QuizService s = new QuizService(repo);
                Result<ImportResult> r = s.importBank("示例", in);
                assertTrue(r.success, r.toString());
                assertEquals(9, r.data.questionCount());
                bankId = r.data.bankId();
                long q = s.getNextUndoneQuestion(bankId, null).data.question().id();
                assertTrue(s.submitAnswer(bankId, q, "D", AnswerMode.QUICK, false).success); // wrong
            }
        }
        assertTrue(Files.size(db) > 0);
        try (SqliteQuizRepository repo = SqliteQuizRepository.open(db)) { // reopen: tables kept, no re-init damage
            QuizService s = new QuizService(repo);
            assertEquals(1, s.listBanks().data.size());
            assertEquals(1, s.listChapters(bankId).data.get(0).wrongCount());
            assertEquals(8, s.getNextUndoneQuestion(bankId, null).data.progress().undone());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            assertEquals(1, s.exportWrongQuestions(bankId, List.of(), out).data);
            assertTrue(s.importBank("错题", new java.io.ByteArrayInputStream(out.toByteArray())).success);
            assertFalse(s.listBanks().data.isEmpty());
        }
    }

    @Test
    void failedImportRollsBackNothingHalfWritten() {
        // a doc with only invalid questions must not create a bank
        byte[] doc = app.quiz.core.TestDocx.build(List.of("一、章", "1. 只有题干"));
        Result<ImportResult> r = service.importBank("bad", new java.io.ByteArrayInputStream(doc));
        assertFalse(r.success);
        assertEquals(1, r.data.failedCount());
        assertEquals(1, service.listBanks().data.size()); // only the sample from setUp
    }
}
