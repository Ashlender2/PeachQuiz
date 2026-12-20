package app.quiz.core.model;

public class Chapter {
    public long id;
    public long bankId;
    /** Full heading as written in the document, e.g. "一、基础知识". */
    public String title;
    public int orderNo;

    public Chapter() {
    }

    public Chapter(long id, long bankId, String title, int orderNo) {
        this.id = id;
        this.bankId = bankId;
        this.title = title;
        this.orderNo = orderNo;
    }

    public Chapter copy() {
        return new Chapter(id, bankId, title, orderNo);
    }
}
