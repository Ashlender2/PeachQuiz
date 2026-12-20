package app.quiz.core.model;

/** Append-only history of graded answers. Never deleted by "redo". */
public class AnswerRecord {
    public long id;
    public long bankId;
    public long questionId;
    public AnswerMode mode;
    public String userAnswer;
    public boolean isCorrect;
    public long answeredAt;
}
