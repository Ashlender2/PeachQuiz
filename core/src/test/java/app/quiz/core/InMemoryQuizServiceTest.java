package app.quiz.core;

import app.quiz.core.repo.InMemoryQuizRepository;
import app.quiz.core.repo.QuizRepository;

class InMemoryQuizServiceTest extends AbstractQuizServiceTest {
    @Override
    protected QuizRepository newRepository() {
        return new InMemoryQuizRepository();
    }
}
