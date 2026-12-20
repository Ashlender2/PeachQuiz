package app.quiz.core.model;

/** A question bank (one imported .docx). Entities are plain mutable holders. */
public class Bank {
    public long id;
    public String name;
    public int questionCount;
    /** epoch millis */
    public long createdAt;

    public Bank() {
    }

    public Bank(long id, String name, int questionCount, long createdAt) {
        this.id = id;
        this.name = name;
        this.questionCount = questionCount;
        this.createdAt = createdAt;
    }

    public Bank copy() {
        return new Bank(id, name, questionCount, createdAt);
    }
}
