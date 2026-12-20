package app.quiz.core.model;

public enum AnswerMode {
    /** Choose, then explicitly confirm; only the confirmed submit is graded. */
    PRACTICE,
    /** Choosing is submitting: graded immediately. */
    QUICK
}
