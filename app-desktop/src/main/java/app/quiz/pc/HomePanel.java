package app.quiz.pc;

import app.quiz.core.model.Bank;
import app.quiz.core.model.QuestionStatus;
import app.quiz.core.service.Dto.ChapterInfo;
import app.quiz.core.service.Dto.QuestionBrief;
import app.quiz.core.service.Dto.Stats;
import app.quiz.core.service.Dto.WrongQuestionView;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;

/**
 * Coordinates the Home tab navigation stack: Banks -> Chapters -> Chapter Preview -> Quiz / Wrong Book.
 */
public class HomePanel extends JPanel {
    private final QuizPcApp app;
    private final CardLayout cards = new CardLayout();
    private final JPanel container = new JPanel(cards);

    private long currentBankId;
    private String currentBankName = "";
    private long currentChapterId;
    private String currentChapterTitle = "";

    private final ScrollablePanel banksBody = new ScrollablePanel();
    private final ScrollablePanel chaptersBody = new ScrollablePanel();
    private final JLabel chaptersHeader = new JLabel();
    private final JPanel previewGrid = new JPanel(new GridLayout(0, 8, 10, 10));
    private final JLabel previewHeader = new JLabel();
    private final JLabel previewSummary = new JLabel();

    private final QuizViewPanel quizView;
    private final WrongBookPanel wrongView;

    public HomePanel(QuizPcApp app) {
        this.app = app;
        setLayout(new BorderLayout());
        setBackground(Theme.BG);

        quizView = new QuizViewPanel(app, this::showPreview, this::returnToWrongBook);
        wrongView = new WrongBookPanel(app, this::showBank, this::startWrongQuiz);

        container.setBackground(Theme.BG);
        container.add(buildBanksView(), "banks");
        container.add(buildChaptersView(), "chapters");
        container.add(buildPreviewView(), "preview");
        container.add(quizView, "quiz");
        container.add(wrongView, "wrong");
        add(container, BorderLayout.CENTER);
    }

    void installKeyBindings() {
        quizView.installKeyBindings();
    }

    // ------------------------------------------------------------------ Banks

    private JPanel buildBanksView() {
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(Theme.BG);
        p.add(pageHeader("我的题库", "点击题库进入章节分类与预览"), BorderLayout.NORTH);

        banksBody.setLayout(new BoxLayout(banksBody, BoxLayout.Y_AXIS));
        banksBody.setBackground(Theme.BG);
        banksBody.setBorder(BorderFactory.createEmptyBorder(18, 24, 24, 24));
        p.add(scroll(banksBody), BorderLayout.CENTER);
        return p;
    }

    public void showBanks() {
        banksBody.removeAll();
        var res = app.service().listBanks();
        List<Bank> banks = res.success && res.data != null ? res.data : List.of();
        if (banks.isEmpty()) {
            JPanel empty = Theme.card();
            empty.setLayout(new BoxLayout(empty, BoxLayout.Y_AXIS));
            JLabel t = new JLabel("还没有已导入的题库");
            t.setFont(Theme.font(Font.BOLD, 17));
            t.setForeground(Theme.TEXT);
            JLabel d = new JLabel("点击下方按钮前往导入 .docx Word 题库、.pqbank 题库包或内置示例题库");
            d.setFont(Theme.font(Font.PLAIN, 13));
            d.setForeground(Theme.TEXT_SUB);
            JButton go = primaryButton("去导入题库");
            go.addActionListener(e -> app.showTab("import"));
            empty.add(t);
            empty.add(Box.createVerticalStrut(8));
            empty.add(d);
            empty.add(Box.createVerticalStrut(16));
            empty.add(go);
            banksBody.add(empty);
        } else {
            for (Bank b : banks) {
                Stats st = app.service().getStats(b.id).data;
                if (st == null) st = new Stats(0, 0, 0, 0);
                int pct = st.total() == 0 ? 0 : Math.round(st.done() * 100f / st.total());
                JPanel card = Theme.card();
                card.setLayout(new BorderLayout(0, 10));
                card.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

                JPanel top = new JPanel(new BorderLayout());
                top.setOpaque(false);
                JLabel name = new JLabel(b.name);
                name.setFont(Theme.font(Font.BOLD, 17));
                name.setForeground(Theme.TEXT);
                JLabel cnt = new JLabel(st.total() + " 题");
                cnt.setFont(Theme.font(Font.BOLD, 12));
                cnt.setForeground(Theme.PRIMARY);
                top.add(name, BorderLayout.WEST);
                top.add(cnt, BorderLayout.EAST);

                JPanel bot = new JPanel(new BorderLayout());
                bot.setOpaque(false);
                JLabel prog = new JLabel("已做 " + st.done() + " / " + st.total() + " (" + pct + "%)");
                prog.setFont(Theme.font(Font.PLAIN, 12));
                prog.setForeground(Theme.TEXT_SUB);
                JLabel wr = new JLabel(st.wrong() > 0 ? "待订正错题 " + st.wrong() : "");
                wr.setFont(Theme.font(Font.PLAIN, 12));
                wr.setForeground(Theme.WRONG);
                bot.add(prog, BorderLayout.WEST);
                bot.add(wr, BorderLayout.EAST);

                card.add(top, BorderLayout.NORTH);
                card.add(progressBar(pct), BorderLayout.CENTER);
                card.add(bot, BorderLayout.SOUTH);
                card.addMouseListener(new MouseAdapter() {
                    @Override public void mouseClicked(MouseEvent e) {
                        showBank(b.id, b.name);
                    }
                });
                banksBody.add(card);
                banksBody.add(Box.createVerticalStrut(12));
            }
        }
        banksBody.revalidate();
        banksBody.repaint();
        cards.show(container, "banks");
    }

    // ------------------------------------------------------------------ Chapters

    private JPanel buildChaptersView() {
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(Theme.BG);

        JPanel top = topBar(chaptersHeader, this::showBanks);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        JButton btnSync = new JButton("同步/导出");
        btnSync.addActionListener(e -> PcDialogs.showSyncDialog(
                this, app, currentBankId, currentBankName, () -> showBank(currentBankId, currentBankName)));
        JButton btnWrong = new JButton("错题本");
        btnWrong.addActionListener(e -> showWrongBook(currentBankId, currentBankName));
        JButton btnCont = primaryButton("继续刷题");
        btnCont.addActionListener(e -> {
            var n = app.service().getNextUndoneQuestion(currentBankId, null).data;
            if (n == null || n.question() == null) {
                app.toast("本库题目已全部做完");
                return;
            }
            var q = n.question();
            showQuiz(q.chapterId(), q.chapterTitle(), q.id());
        });
        actions.add(btnSync);
        actions.add(btnWrong);
        actions.add(btnCont);
        top.add(actions, BorderLayout.EAST);
        p.add(top, BorderLayout.NORTH);

        chaptersBody.setLayout(new BoxLayout(chaptersBody, BoxLayout.Y_AXIS));
        chaptersBody.setBackground(Theme.BG);
        chaptersBody.setBorder(BorderFactory.createEmptyBorder(18, 24, 24, 24));
        p.add(scroll(chaptersBody), BorderLayout.CENTER);
        return p;
    }

    public void showBank(long bankId, String bankName) {
        currentBankId = bankId;
        currentBankName = bankName;
        chaptersHeader.setText(bankName);
        chaptersBody.removeAll();
        var res = app.service().listChapters(bankId);
        List<ChapterInfo> list = res.success && res.data != null ? res.data : List.of();
        for (ChapterInfo c : list) {
            int pct = c.totalCount() == 0 ? 0 : Math.round(c.doneCount() * 100f / c.totalCount());
            JPanel card = Theme.card();
            card.setLayout(new BorderLayout(0, 8));
            card.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

            JLabel t = new JLabel(c.chapter().title);
            t.setFont(Theme.font(Font.BOLD, 16));
            t.setForeground(Theme.TEXT);

            JPanel bot = new JPanel(new BorderLayout());
            bot.setOpaque(false);
            JLabel m = new JLabel("已做 " + c.doneCount() + " / " + c.totalCount() + " · 未做 " + c.undoneCount());
            m.setFont(Theme.font(Font.PLAIN, 12));
            m.setForeground(Theme.TEXT_SUB);
            JLabel w = new JLabel(c.wrongCount() > 0 ? "错题 " + c.wrongCount() : "");
            w.setFont(Theme.font(Font.PLAIN, 12));
            w.setForeground(Theme.WRONG);
            bot.add(m, BorderLayout.WEST);
            bot.add(w, BorderLayout.EAST);

            card.add(t, BorderLayout.NORTH);
            card.add(progressBar(pct), BorderLayout.CENTER);
            card.add(bot, BorderLayout.SOUTH);
            card.addMouseListener(new MouseAdapter() {
                @Override public void mouseClicked(MouseEvent e) {
                    showPreview(c.chapter().id, c.chapter().title);
                }
            });
            chaptersBody.add(card);
            chaptersBody.add(Box.createVerticalStrut(10));
        }
        chaptersBody.revalidate();
        chaptersBody.repaint();
        cards.show(container, "chapters");
    }

    // ------------------------------------------------------------------ Chapter preview

    private JPanel buildPreviewView() {
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(Theme.BG);

        JPanel top = topBar(previewHeader, () -> showBank(currentBankId, currentBankName));
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        JButton btnReset = new JButton("重刷本章");
        btnReset.addActionListener(e -> {
            Object[] opts = {"重刷本章错题", "重刷本章全部", "取消"};
            int pick = JOptionPane.showOptionDialog(this,
                    "请选择重刷范围（保留答题历史与错题记录）：",
                    "重刷本章",
                    JOptionPane.DEFAULT_OPTION,
                    JOptionPane.QUESTION_MESSAGE,
                    null, opts, opts[0]);
            if (pick == 0) {
                var r = app.service().resetWrongQuestionsToUndone(currentBankId, List.of(currentChapterId));
                app.toast("已重置本章 " + r.data + " 道错题");
                showPreview(currentChapterId, currentChapterTitle);
            } else if (pick == 1) {
                var r = app.service().resetChapterQuestionsToUndone(currentBankId, List.of(currentChapterId));
                app.toast("已重置本章全部 " + r.data + " 题");
                showPreview(currentChapterId, currentChapterTitle);
            }
        });
        JButton btnStart = primaryButton("从下一未做开始");
        btnStart.addActionListener(e -> {
            var list = app.service().listChapterQuestions(currentBankId, currentChapterId).data;
            if (list == null || list.isEmpty()) return;
            for (QuestionBrief q : list) {
                if (q.status() == QuestionStatus.UNDONE) {
                    showQuiz(currentChapterId, currentChapterTitle, q.id());
                    return;
                }
            }
            showQuiz(currentChapterId, currentChapterTitle, list.get(0).id());
        });
        actions.add(btnReset);
        actions.add(btnStart);
        top.add(actions, BorderLayout.EAST);
        p.add(top, BorderLayout.NORTH);

        JPanel body = new JPanel(new BorderLayout(0, 14));
        body.setBackground(Theme.BG);
        body.setBorder(BorderFactory.createEmptyBorder(18, 24, 24, 24));
        previewSummary.setFont(Theme.font(Font.PLAIN, 13));
        previewSummary.setForeground(Theme.TEXT_SUB);
        body.add(previewSummary, BorderLayout.NORTH);

        JPanel gridWrap = new JPanel(new BorderLayout());
        gridWrap.setOpaque(false);
        gridWrap.add(previewGrid, BorderLayout.NORTH);
        gridWrap.addComponentListener(new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent e) {
                int cols = Math.max(4, Math.min(16, (gridWrap.getWidth() + 10) / 78));
                if (((GridLayout) previewGrid.getLayout()).getColumns() != cols) {
                    ((GridLayout) previewGrid.getLayout()).setColumns(cols);
                    previewGrid.revalidate();
                }
            }
        });
        previewGrid.setOpaque(false);
        body.add(scroll(gridWrap), BorderLayout.CENTER);
        p.add(body, BorderLayout.CENTER);
        return p;
    }

    private void showPreview(long chapterId, String title) {
        currentChapterId = chapterId;
        currentChapterTitle = title;
        previewHeader.setText(title);
        var res = app.service().listChapterQuestions(currentBankId, chapterId);
        List<QuestionBrief> chapterOrder = res.success && res.data != null ? res.data : List.of();
        previewGrid.removeAll();
        int done = 0;
        for (QuestionBrief q : chapterOrder) {
            if (q.status() == QuestionStatus.DONE) done++;
            JButton tile = new JButton(String.valueOf(q.orderNo()));
            tile.setFont(Theme.font(Font.BOLD, 15));
            tile.setPreferredSize(new Dimension(64, 52));
            tile.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            tile.setFocusPainted(false);
            if (q.status() == QuestionStatus.DONE) {
                boolean ok = Boolean.TRUE.equals(q.isCorrect());
                tile.setBackground(ok ? Theme.CORRECT_BG : Theme.WRONG_BG);
                tile.setForeground(ok ? Theme.CORRECT : Theme.WRONG);
                tile.setBorder(BorderFactory.createLineBorder(ok ? Theme.CORRECT_STROKE : Theme.WRONG_STROKE, 1, true));
            } else {
                tile.setBackground(Theme.SURFACE);
                tile.setForeground(Theme.TEXT);
                tile.setBorder(BorderFactory.createLineBorder(Theme.STROKE, 1, true));
            }
            tile.addActionListener(e -> showQuiz(chapterId, title, q.id()));
            previewGrid.add(tile);
        }
        previewSummary.setText("共 " + chapterOrder.size() + " 题 · 已做 " + done + " · 未做 "
                + (chapterOrder.size() - done) + "    点击题号进入刷题界面");
        int availW = previewGrid.getParent() != null && previewGrid.getParent().getWidth() > 0
                ? previewGrid.getParent().getWidth()
                : Math.max(480, getWidth() - 64);
        int cols = Math.max(4, Math.min(16, (availW + 10) / 78));
        ((GridLayout) previewGrid.getLayout()).setColumns(cols);
        previewGrid.revalidate();
        previewGrid.repaint();
        cards.show(container, "preview");
    }

    // ------------------------------------------------------------------ Delegated views

    private void showQuiz(long chapterId, String chapterTitle, long questionId) {
        currentChapterId = chapterId;
        currentChapterTitle = chapterTitle;
        if (quizView.openChapter(currentBankId, chapterId, chapterTitle, questionId)) {
            cards.show(container, "quiz");
            quizView.requestFocusInWindow();
        }
    }

    private void startWrongQuiz(long bankId, long startQid, boolean reviewMode, List<WrongQuestionView> scope) {
        if (quizView.openWrongQuiz(bankId, startQid, reviewMode, scope)) {
            cards.show(container, "quiz");
            quizView.requestFocusInWindow();
        }
    }

    public void showWrongBook(long bankId, String bankName) {
        currentBankId = bankId;
        currentBankName = bankName;
        wrongView.open(bankId, bankName);
        cards.show(container, "wrong");
    }

    private void returnToWrongBook() {
        wrongView.refreshKeepingSelection();
        cards.show(container, "wrong");
    }

    // ------------------------------------------------------------------ Shared UI helpers

    static JPanel pageHeader(String title, String sub) {
        JPanel h = new JPanel(new GridLayout(2, 1, 0, 2));
        h.setBackground(Theme.SURFACE);
        h.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.STROKE),
                BorderFactory.createEmptyBorder(18, 24, 16, 24)));
        JLabel t = new JLabel(title);
        t.setFont(Theme.font(Font.BOLD, 22));
        t.setForeground(Theme.TEXT);
        JLabel s = new JLabel(sub);
        s.setFont(Theme.font(Font.PLAIN, 13));
        s.setForeground(Theme.TEXT_SUB);
        h.add(t);
        h.add(s);
        return h;
    }

    static JPanel topBar(JLabel title, Runnable onBack) {
        JPanel p = new JPanel(new BorderLayout(12, 0));
        p.setBackground(Theme.SURFACE);
        p.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.STROKE),
                BorderFactory.createEmptyBorder(12, 18, 12, 18)));
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        left.setOpaque(false);
        JButton back = new JButton("← 返回");
        back.setFocusable(false);
        back.addActionListener(e -> onBack.run());
        title.setFont(Theme.font(Font.BOLD, 17));
        title.setForeground(Theme.TEXT);
        left.add(back);
        left.add(title);
        p.add(left, BorderLayout.WEST);
        return p;
    }

    static JButton primaryButton(String text) {
        JButton b = new JButton(text);
        b.setBackground(Theme.PRIMARY);
        b.setForeground(Color.WHITE);
        b.setFont(Theme.font(Font.BOLD, 13));
        return b;
    }

    static JProgressBar progressBar(int pct) {
        JProgressBar pb = new JProgressBar(0, 100);
        pb.setValue(pct);
        pb.setPreferredSize(new Dimension(0, 7));
        pb.setForeground(Theme.PRIMARY);
        pb.setBackground(new Color(0xED, 0xF0, 0xF5));
        pb.setBorderPainted(false);
        return pb;
    }

    static JScrollPane scroll(JComponent c) {
        JScrollPane sp = new JScrollPane(c);
        sp.setBorder(null);
        sp.getVerticalScrollBar().setUnitIncrement(16);
        return sp;
    }
}
