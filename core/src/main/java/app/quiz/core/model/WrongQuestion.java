package app.quiz.core.model;

public class WrongQuestion {
    public long id;
    public long bankId;
    public long chapterId;
    public long questionId;
    public int wrongCount;
    public long lastWrongAt;
    public String lastUserAnswer;
    /** true once the question was re-done correctly after being wrong (record is kept). */
    public boolean resolved;

    public WrongQuestion copy() {
        WrongQuestion w = new WrongQuestion();
        w.id = id;
        w.bankId = bankId;
        w.chapterId = chapterId;
        w.questionId = questionId;
        w.wrongCount = wrongCount;
        w.lastWrongAt = lastWrongAt;
        w.lastUserAnswer = lastUserAnswer;
        w.resolved = resolved;
        return w;
    }
}
