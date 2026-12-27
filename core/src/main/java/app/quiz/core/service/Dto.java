package app.quiz.core.service;

import app.quiz.core.model.Chapter;
import app.quiz.core.model.Question;
import app.quiz.core.model.QuestionStatus;
import app.quiz.core.model.WrongQuestion;
import app.quiz.core.parser.ParsedBank;

import java.util.List;
import java.util.Map;

/** Immutable DTOs returned by {@link QuizService}. */
public final class Dto {
    private Dto() {
    }

    public record ImportResult(long bankId, int questionCount, int failedCount, List<ParsedBank.Error> errors) {
    }

    public record ChapterInfo(Chapter chapter, int totalCount, int doneCount, int undoneCount, int wrongCount) {
    }

    public record Progress(int total, int done, int undone) {
    }

    /** A question for answering: deliberately has NO answer and NO explanation. */
    public record QuestionView(long id, long bankId, long chapterId, String chapterTitle, int orderNo,
                               String stem, Map<String, String> options, boolean multiple) {
    }

    /** question == null means nothing left to do in the scope. */
    public record NextQuestion(QuestionView question, Progress progress) {
    }

    /**
     * graded=false: practice answer only saved (isCorrect/correctAnswer/explanation are null, next is null).
     */
    public record SubmitResult(boolean graded, Boolean isCorrect, String userAnswer, String correctAnswer,
                               String explanation, NextQuestion next) {
    }

    /** Row of the chapter preview: no answer/explanation. */
    public record QuestionBrief(long id, int orderNo, String stem, QuestionStatus status, Boolean isCorrect) {
    }

    /**
     * One question for display. While UNDONE: userAnswer/isCorrect/correctAnswer/explanation are null.
     * Once DONE: they carry the result and the explanation.
     */
    public record QuestionDetail(QuestionView question, QuestionStatus status, String userAnswer,
                                 Boolean isCorrect, String correctAnswer, String explanation) {
    }

    /** bankId == null in getStats means all banks. */
    public record Stats(int total, int done, int correct, int wrong) {
    }

    /** Result of importing a SHA-256 verified progress record code. */
    public record SyncResult(int totalInCode, int matchedCount, int updatedCount, int wrongSyncedCount,
                             int unmatchedCount, boolean bankHashMatched) {
    }

    public record WrongQuestionView(WrongQuestion record, Question question, String chapterTitle) {
    }
}
