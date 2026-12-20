package app.quiz.desktop;

import app.quiz.core.service.QuizService;

import java.nio.file.Path;

/** Convenience factory: service backed by a SQLite file (created on first use). */
public final class DesktopQuiz {
    private DesktopQuiz() {
    }

    public static QuizService open(Path dbFile) {
        return new QuizService(SqliteQuizRepository.open(dbFile));
    }
}
