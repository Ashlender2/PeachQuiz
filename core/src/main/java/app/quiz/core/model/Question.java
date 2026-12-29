package app.quiz.core.model;

import java.util.LinkedHashMap;
import java.util.Map;

public class Question {
    public long id;
    public long bankId;
    public long chapterId;
    /** The number in "1." from the document. */
    public int orderNo;
    public String stem;
    /** Ordered map letter -> text, e.g. A -> "..." */
    public Map<String, String> options = new LinkedHashMap<>();
    /** Normalized: upper-case letters, sorted, no separators ("A", "ABC"). */
    public String answer;
    public String explanation;
    public QuestionStatus status = QuestionStatus.UNDONE;
    public String lastUserAnswer;
    public Boolean isCorrect;
    /** epoch millis, null if never graded */
    public Long answeredAt;

    public String displayExplanation() {
        return explanation == null || explanation.isBlank() ? "无" : explanation;
    }

    public Question copy() {
        Question q = new Question();
        q.id = id;
        q.bankId = bankId;
        q.chapterId = chapterId;
        q.orderNo = orderNo;
        q.stem = stem;
        q.options = new LinkedHashMap<>(options);
        q.answer = answer;
        q.explanation = explanation;
        q.status = status;
        q.lastUserAnswer = lastUserAnswer;
        q.isCorrect = isCorrect;
        q.answeredAt = answeredAt;
        return q;
    }
}
