package app.quiz.pc;

import app.quiz.core.model.AnswerMode;
import app.quiz.core.model.Bank;
import app.quiz.core.model.QuestionStatus;
import app.quiz.core.service.Dto.ChapterInfo;
import app.quiz.core.service.Dto.QuestionBrief;
import app.quiz.core.service.Dto.QuestionDetail;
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
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.filechooser.FileNameExtensionFilter;

public class HomePanel extends JPanel {
    private final QuizPcApp app;
    private final CardLayout cards = new CardLayout();
    private final JPanel container = new JPanel(cards);

    // State
    private long currentBankId;
    private String currentBankName = "";
    private long currentChapterId;
    private String currentChapterTitle = "";
    private List<QuestionBrief> chapterOrder = new ArrayList<>();
    private int currentIndex = 0;
    private QuestionDetail currentDetail;
    private final TreeSet<String> selected = new TreeSet<>();
    private AnswerMode mode;

    // Views
    private final JPanel banksBody = new JPanel();
    private final JPanel chaptersBody = new JPanel();
    private final JLabel chaptersHeader = new JLabel();
    private final JPanel previewGrid = new JPanel(new GridLayout(0, 8, 10, 10));
    private final JLabel previewHeader = new JLabel();
    private final JLabel previewSummary = new JLabel();

    // Quiz view components
    private final JLabel quizHeader = new JLabel();
    private final JButton btnMode = new JButton();
    private final JProgressBar quizPb = new JProgressBar(0, 100);
    private final JLabel qBadge = new JLabel();
    private final JLabel qPos = new JLabel();
    private final JTextArea qStem = new JTextArea();
    private final JPanel optionsBox = new JPanel();
    private final JButton btnSubmit = new JButton("确认提交");
    private final JPanel resultCard = new JPanel();
    private final JLabel resultTitle = new JLabel();
    private final JLabel resultAns = new JLabel();
    private final JTextArea resultExp = new JTextArea();
    private final JButton btnPrev = new JButton("← 上一题");
    private final JButton btnNext = new JButton("下一题 →");
    private final JButton btnRedoOne = new JButton("重刷本题");

    // Wrong book components
    private final JLabel wrongHeader = new JLabel();
    private final JPanel wrongChips = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
    private final JPanel wrongBody = new JPanel();
    private final Set<Long> wrongFilter = new LinkedHashSet<>();

    public HomePanel(QuizPcApp app) {
        this.app = app;
        this.mode = app.defaultMode();
        setLayout(new BorderLayout());
        setBackground(Theme.BG);

        container.setBackground(Theme.BG);
        container.add(buildBanksView(), "banks");
        container.add(buildChaptersView(), "chapters");
        container.add(buildPreviewView(), "preview");
        container.add(buildQuizView(), "quiz");
        container.add(buildWrongView(), "wrong");
        add(container, BorderLayout.CENTER);
        installKeyBindings();
    }

    // ------------------------------------------------------------------ Banks

    private JPanel buildBanksView() {
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(Theme.BG);
        p.add(pageHeader("我的题库", "点击题库进入章节分类与预览"), BorderLayout.NORTH);

        banksBody.setLayout(new BoxLayout(banksBody, BoxLayout.Y_AXIS));
        banksBody.setBackground(Theme.BG);
        banksBody.setBorder(BorderFactory.createEmptyBorder(18, 24, 24, 24));
        JScrollPane sp = scroll(banksBody);
        p.add(sp, BorderLayout.CENTER);
        return p;
    }

    public void showBanks() {
        banksBody.removeAll();
        var res = app.service().listBanks();
        List<Bank> banks = res.success && res.data != null ? res.data : List.of();
        if (banks.isEmpty()) {
            JPanel empty = Theme.card();
            empty.setLayout(new BoxLayout(empty, BoxLayout.Y_AXIS));
            empty.setMaximumSize(new Dimension(520, 180));
            JLabel t = new JLabel("还没有已导入的题库");
            t.setFont(Theme.font(Font.BOLD, 17));
            t.setForeground(Theme.TEXT);
            JLabel d = new JLabel("点击下方按钮前往导入 .docx Word 题库或内置示例题库");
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
                card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 110));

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

                JProgressBar pb = progressBar(pct);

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
                card.add(pb, BorderLayout.CENTER);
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

        JPanel top = topBar(chaptersHeader, () -> showBanks());
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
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
            card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 98));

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
            int ok = JOptionPane.showConfirmDialog(this, "将本章全部题目重置为未做？（保留答题历史与错题记录）",
                    "重刷本章", JOptionPane.OK_CANCEL_OPTION);
            if (ok == JOptionPane.OK_OPTION) {
                var r = app.service().resetChapterQuestionsToUndone(currentBankId, List.of(currentChapterId));
                app.toast("已重置 " + r.data + " 题");
                showPreview(currentChapterId, currentChapterTitle);
            }
        });
        JButton btnStart = primaryButton("从下一未做开始");
        btnStart.addActionListener(e -> {
            for (QuestionBrief q : chapterOrder) {
                if (q.status() == QuestionStatus.UNDONE) {
                    showQuiz(currentChapterId, currentChapterTitle, q.id());
                    return;
                }
            }
            if (!chapterOrder.isEmpty()) showQuiz(currentChapterId, currentChapterTitle, chapterOrder.get(0).id());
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
        chapterOrder = res.success && res.data != null ? res.data : List.of();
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
        previewGrid.revalidate();
        previewGrid.repaint();
        cards.show(container, "preview");
    }

    // ------------------------------------------------------------------ Quiz

    private JPanel buildQuizView() {
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(Theme.BG);

        JPanel top = topBar(quizHeader, () -> showPreview(currentChapterId, currentChapterTitle));
        btnMode.addActionListener(e -> {
            mode = mode == AnswerMode.PRACTICE ? AnswerMode.QUICK : AnswerMode.PRACTICE;
            app.setDefaultMode(mode);
            updateModeBtn();
            updateSubmitBtn();
        });
        top.add(btnMode, BorderLayout.EAST);

        JPanel north = new JPanel(new BorderLayout());
        north.add(top, BorderLayout.NORTH);
        quizPb.setPreferredSize(new Dimension(0, 4));
        quizPb.setForeground(Theme.PRIMARY);
        quizPb.setBackground(Theme.STROKE);
        quizPb.setBorderPainted(false);
        north.add(quizPb, BorderLayout.SOUTH);
        p.add(north, BorderLayout.NORTH);

        JPanel center = new JPanel();
        center.setLayout(new BoxLayout(center, BoxLayout.Y_AXIS));
        center.setBackground(Theme.BG);
        center.setBorder(BorderFactory.createEmptyBorder(22, 32, 24, 32));

        JPanel meta = new JPanel(new BorderLayout());
        meta.setOpaque(false);
        meta.setMaximumSize(new Dimension(860, 26));
        qBadge.setFont(Theme.font(Font.BOLD, 12));
        qBadge.setForeground(Theme.PRIMARY);
        qPos.setFont(Theme.font(Font.PLAIN, 12));
        qPos.setForeground(Theme.TEXT_SUB);
        meta.add(qBadge, BorderLayout.WEST);
        meta.add(qPos, BorderLayout.EAST);

        qStem.setEditable(false);
        qStem.setLineWrap(true);
        qStem.setWrapStyleWord(true);
        qStem.setOpaque(false);
        qStem.setFont(Theme.font(Font.BOLD, 18));
        qStem.setForeground(Theme.TEXT);
        qStem.setMaximumSize(new Dimension(860, 300));
        qStem.setAlignmentX(JComponent.LEFT_ALIGNMENT);

        optionsBox.setLayout(new BoxLayout(optionsBox, BoxLayout.Y_AXIS));
        optionsBox.setOpaque(false);
        optionsBox.setMaximumSize(new Dimension(860, 600));
        optionsBox.setAlignmentX(JComponent.LEFT_ALIGNMENT);

        btnSubmit.setBackground(Theme.PRIMARY);
        btnSubmit.setForeground(Color.WHITE);
        btnSubmit.setFont(Theme.font(Font.BOLD, 14));
        btnSubmit.setPreferredSize(new Dimension(160, 42));
        btnSubmit.setMaximumSize(new Dimension(200, 42));
        btnSubmit.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        btnSubmit.addActionListener(e -> submitSelected());

        resultCard.setLayout(new BoxLayout(resultCard, BoxLayout.Y_AXIS));
        resultCard.setMaximumSize(new Dimension(860, 400));
        resultCard.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        resultTitle.setFont(Theme.font(Font.BOLD, 16));
        resultAns.setFont(Theme.font(Font.PLAIN, 14));
        resultAns.setForeground(Theme.TEXT);
        resultExp.setEditable(false);
        resultExp.setLineWrap(true);
        resultExp.setWrapStyleWord(true);
        resultExp.setOpaque(false);
        resultExp.setFont(Theme.font(Font.PLAIN, 14));
        resultExp.setForeground(Theme.TEXT);
        resultCard.add(resultTitle);
        resultCard.add(Box.createVerticalStrut(6));
        resultCard.add(resultAns);
        resultCard.add(Box.createVerticalStrut(10));
        JLabel el = new JLabel("解析");
        el.setFont(Theme.font(Font.BOLD, 12));
        el.setForeground(Theme.TEXT_SUB);
        resultCard.add(el);
        resultCard.add(Box.createVerticalStrut(4));
        resultCard.add(resultExp);

        meta.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        center.add(meta);
        center.add(Box.createVerticalStrut(14));
        center.add(qStem);
        center.add(Box.createVerticalStrut(18));
        center.add(optionsBox);
        center.add(Box.createVerticalStrut(14));
        center.add(btnSubmit);
        center.add(Box.createVerticalStrut(18));
        center.add(resultCard);
        p.add(scroll(center), BorderLayout.CENTER);

        JPanel bot = new JPanel(new BorderLayout());
        bot.setBackground(Theme.SURFACE);
        bot.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.STROKE),
                BorderFactory.createEmptyBorder(10, 24, 10, 24)));
        btnPrev.addActionListener(e -> {
            if (currentIndex > 0) loadQuestion(currentIndex - 1);
        });
        btnNext.addActionListener(e -> {
            if (currentIndex + 1 < chapterOrder.size()) loadQuestion(currentIndex + 1);
        });
        btnRedoOne.addActionListener(e -> {
            if (currentDetail == null) return;
            app.service().resetSingleQuestion(currentBankId, currentDetail.question().id());
            loadQuestion(currentIndex);
        });
        JPanel mid = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        mid.setOpaque(false);
        mid.add(btnRedoOne);
        bot.add(btnPrev, BorderLayout.WEST);
        bot.add(mid, BorderLayout.CENTER);
        bot.add(btnNext, BorderLayout.EAST);
        p.add(bot, BorderLayout.SOUTH);
        return p;
    }

    private void showQuiz(long chapterId, String chapterTitle, long questionId) {
        currentChapterId = chapterId;
        currentChapterTitle = chapterTitle;
        quizHeader.setText(chapterTitle);
        mode = app.defaultMode();
        updateModeBtn();
        var res = app.service().listChapterQuestions(currentBankId, chapterId);
        chapterOrder = res.success && res.data != null ? res.data : List.of();
        currentIndex = 0;
        for (int i = 0; i < chapterOrder.size(); i++) {
            if (chapterOrder.get(i).id() == questionId) {
                currentIndex = i;
                break;
            }
        }
        loadQuestion(currentIndex);
        cards.show(container, "quiz");
    }

    private void loadQuestion(int idx) {
        currentIndex = idx;
        long qid = chapterOrder.get(idx).id();
        currentDetail = app.service().getQuestionDetail(currentBankId, qid).data;
        selected.clear();
        renderQuiz();
    }

    private void renderQuiz() {
        if (currentDetail == null) return;
        var q = currentDetail.question();
        boolean done = currentDetail.status() == QuestionStatus.DONE;
        qBadge.setText((q.multiple() ? "多选题" : "单选题") + " · " + (done ? "已完成" : "未完成"));
        qPos.setText((currentIndex + 1) + " / " + chapterOrder.size());
        quizPb.setValue(chapterOrder.isEmpty() ? 0 : Math.round((currentIndex + 1) * 100f / chapterOrder.size()));
        qStem.setText(q.orderNo() + ". " + q.stem());

        btnPrev.setEnabled(currentIndex > 0);
        btnNext.setEnabled(currentIndex + 1 < chapterOrder.size());
        btnRedoOne.setVisible(done);

        renderOptions();
        updateSubmitBtn();

        resultCard.setVisible(done);
        if (done) {
            boolean ok = Boolean.TRUE.equals(currentDetail.isCorrect());
            resultCard.setBackground(ok ? Theme.CORRECT_BG : Theme.WRONG_BG);
            resultCard.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(ok ? Theme.CORRECT_STROKE : Theme.WRONG_STROKE, 1, true),
                    BorderFactory.createEmptyBorder(14, 18, 14, 18)));
            resultTitle.setText(ok ? "回答正确" : "回答错误");
            resultTitle.setForeground(ok ? Theme.CORRECT : Theme.WRONG);
            resultAns.setText("你的答案：" + currentDetail.userAnswer() + "    正确答案：" + currentDetail.correctAnswer());
            resultExp.setText(currentDetail.explanation());
        }
        revalidate();
        repaint();
    }

    private void renderOptions() {
        optionsBox.removeAll();
        var q = currentDetail.question();
        boolean done = currentDetail.status() == QuestionStatus.DONE;
        String correct = done && currentDetail.correctAnswer() != null ? currentDetail.correctAnswer() : "";
        String user = done && currentDetail.userAnswer() != null ? currentDetail.userAnswer() : "";

        for (Map.Entry<String, String> e : q.options().entrySet()) {
            String key = e.getKey();
            JPanel row = new JPanel(new BorderLayout(12, 0));
            row.setMaximumSize(new Dimension(860, 120));
            row.setAlignmentX(JComponent.LEFT_ALIGNMENT);

            Color bg = Theme.SURFACE, border = Theme.STROKE, keyColor = Theme.TEXT_SUB;
            if (done) {
                if (correct.contains(key)) {
                    bg = Theme.CORRECT_BG; border = Theme.CORRECT; keyColor = Theme.CORRECT;
                } else if (user.contains(key)) {
                    bg = Theme.WRONG_BG; border = Theme.WRONG; keyColor = Theme.WRONG;
                }
            } else if (selected.contains(key)) {
                bg = Theme.PRIMARY_BG; border = Theme.PRIMARY; keyColor = Theme.PRIMARY;
            }
            row.setBackground(bg);
            row.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(border, selected.contains(key) || done ? 2 : 1, true),
                    BorderFactory.createEmptyBorder(12, 16, 12, 16)));

            JLabel k = new JLabel(key);
            k.setFont(Theme.font(Font.BOLD, 15));
            k.setForeground(keyColor);
            k.setPreferredSize(new Dimension(24, 24));
            JLabel t = new JLabel("<html>" + esc(e.getValue()) + "</html>");
            t.setFont(Theme.font(Font.PLAIN, 15));
            t.setForeground(Theme.TEXT);
            row.add(k, BorderLayout.WEST);
            row.add(t, BorderLayout.CENTER);
            if (!done) {
                row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                row.addMouseListener(new MouseAdapter() {
                    @Override public void mouseClicked(MouseEvent ev) {
                        onOptionTap(key);
                    }
                });
            }
            optionsBox.add(row);
            optionsBox.add(Box.createVerticalStrut(10));
        }
    }

    private void onOptionTap(String key) {
        if (currentDetail == null || currentDetail.status() == QuestionStatus.DONE) return;
        if (currentDetail.question().multiple()) {
            if (selected.contains(key)) selected.remove(key);
            else selected.add(key);
            renderOptions();
            updateSubmitBtn();
        } else {
            selected.clear();
            selected.add(key);
            if (mode == AnswerMode.QUICK) {
                submitSelected();
            } else {
                renderOptions();
                updateSubmitBtn();
                app.service().submitAnswer(currentBankId, currentDetail.question().id(), key, AnswerMode.PRACTICE, false);
            }
        }
    }

    private void submitSelected() {
        if (currentDetail == null || selected.isEmpty()) return;
        StringBuilder sb = new StringBuilder();
        for (String s : selected) sb.append(s);
        var sr = app.service().submitAnswer(currentBankId, currentDetail.question().id(), sb.toString(), mode, true);
        if (sr.success) {
            currentDetail = app.service().getQuestionDetail(currentBankId, currentDetail.question().id()).data;
            renderQuiz();
        }
    }

    private void updateModeBtn() {
        btnMode.setText(mode == AnswerMode.QUICK ? "快刷模式（选完即批）" : "练习模式（确认批改）");
    }

    private void updateSubmitBtn() {
        if (currentDetail == null || currentDetail.status() == QuestionStatus.DONE) {
            btnSubmit.setVisible(false);
            return;
        }
        btnSubmit.setVisible(mode == AnswerMode.PRACTICE || currentDetail.question().multiple());
        btnSubmit.setEnabled(!selected.isEmpty());
    }

    void installKeyBindings() {
        var im = getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
        var am = getActionMap();
        im.clear();
        am.clear();
        KeyBindings kb = app.keyBindings();

        KeyBindings.Action[] optActions = {
                KeyBindings.Action.OPT_A, KeyBindings.Action.OPT_B,
                KeyBindings.Action.OPT_C, KeyBindings.Action.OPT_D, KeyBindings.Action.OPT_E
        };
        String[] letters = {"A", "B", "C", "D", "E"};
        for (int i = 0; i < optActions.length; i++) {
            String letter = letters[i];
            var a = optActions[i];
            im.put(kb.get(a), a.name());
            am.put(a.name(), new AbstractAction() {
                @Override public void actionPerformed(java.awt.event.ActionEvent e) {
                    if (currentDetail != null && currentDetail.question().options().containsKey(letter)) {
                        onOptionTap(letter);
                    }
                }
            });
        }
        im.put(kb.get(KeyBindings.Action.SUBMIT), "SUBMIT");
        am.put("SUBMIT", new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) {
                if (btnSubmit.isVisible() && btnSubmit.isEnabled()) submitSelected();
            }
        });
        im.put(kb.get(KeyBindings.Action.PREV), "PREV");
        am.put("PREV", new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) {
                if (currentIndex > 0) loadQuestion(currentIndex - 1);
            }
        });
        im.put(kb.get(KeyBindings.Action.NEXT), "NEXT");
        am.put("NEXT", new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) {
                if (currentIndex + 1 < chapterOrder.size()) loadQuestion(currentIndex + 1);
            }
        });
    }

    // ------------------------------------------------------------------ Wrong book

    private JPanel buildWrongView() {
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(Theme.BG);
        JPanel top = topBar(wrongHeader, () -> showBank(currentBankId, currentBankName));
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        JButton btnReset = new JButton("重刷选中章节错题");
        btnReset.addActionListener(e -> {
            var r = app.service().resetWrongQuestionsToUndone(currentBankId, new ArrayList<>(wrongFilter));
            app.toast(r.success ? "已重置 " + r.data + " 道错题为未做" : r.message);
        });
        JButton btnExport = primaryButton("导出 .docx");
        btnExport.addActionListener(e -> exportWrong());
        actions.add(btnReset);
        actions.add(btnExport);
        top.add(actions, BorderLayout.EAST);

        JPanel north = new JPanel(new BorderLayout());
        north.add(top, BorderLayout.NORTH);
        wrongChips.setBackground(Theme.SURFACE);
        wrongChips.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.STROKE),
                BorderFactory.createEmptyBorder(6, 20, 8, 20)));
        north.add(wrongChips, BorderLayout.SOUTH);
        p.add(north, BorderLayout.NORTH);

        wrongBody.setLayout(new BoxLayout(wrongBody, BoxLayout.Y_AXIS));
        wrongBody.setBackground(Theme.BG);
        wrongBody.setBorder(BorderFactory.createEmptyBorder(18, 24, 24, 24));
        p.add(scroll(wrongBody), BorderLayout.CENTER);
        return p;
    }

    public void showWrongBook(long bankId, String bankName) {
        currentBankId = bankId;
        currentBankName = bankName;
        wrongHeader.setText(bankName + " · 错题本");
        wrongFilter.clear();
        wrongChips.removeAll();
        var chapters = app.service().listChapters(bankId).data;
        if (chapters != null) {
            for (ChapterInfo c : chapters) {
                JCheckBox cb = new JCheckBox(c.chapter().title + " (" + c.wrongCount() + ")");
                cb.setOpaque(false);
                cb.setFont(Theme.font(Font.PLAIN, 13));
                cb.addActionListener(e -> {
                    if (cb.isSelected()) wrongFilter.add(c.chapter().id);
                    else wrongFilter.remove(c.chapter().id);
                    reloadWrongList();
                });
                wrongChips.add(cb);
            }
        }
        reloadWrongList();
        cards.show(container, "wrong");
    }

    private void reloadWrongList() {
        wrongBody.removeAll();
        var res = app.service().listWrongQuestions(currentBankId, new ArrayList<>(wrongFilter));
        List<WrongQuestionView> list = res.success && res.data != null ? res.data : List.of();
        if (list.isEmpty()) {
            JLabel empty = new JLabel("当前筛选范围内没有错题");
            empty.setFont(Theme.font(Font.PLAIN, 14));
            empty.setForeground(Theme.TEXT_SUB);
            wrongBody.add(empty);
        } else {
            for (WrongQuestionView w : list) {
                JPanel c = Theme.card();
                c.setLayout(new BoxLayout(c, BoxLayout.Y_AXIS));
                c.setMaximumSize(new Dimension(Integer.MAX_VALUE, 200));
                JLabel meta = new JLabel(w.chapterTitle() + " · 第 " + w.question().orderNo + " 题 · 错 " + w.record().wrongCount + " 次");
                meta.setFont(Theme.font(Font.PLAIN, 12));
                meta.setForeground(Theme.WRONG);
                JLabel stem = new JLabel("<html>" + esc(w.question().stem) + "</html>");
                stem.setFont(Theme.font(Font.BOLD, 14));
                stem.setForeground(Theme.TEXT);
                JLabel ans = new JLabel("答案：" + w.question().answer + "（上次选 " + w.record().lastUserAnswer + "）");
                ans.setFont(Theme.font(Font.PLAIN, 13));
                ans.setForeground(Theme.CORRECT);
                JLabel exp = new JLabel("<html>解析：" + esc(w.question().explanation) + "</html>");
                exp.setFont(Theme.font(Font.PLAIN, 12));
                exp.setForeground(Theme.TEXT_SUB);
                c.add(meta);
                c.add(Box.createVerticalStrut(6));
                c.add(stem);
                c.add(Box.createVerticalStrut(6));
                c.add(ans);
                c.add(Box.createVerticalStrut(4));
                c.add(exp);
                wrongBody.add(c);
                wrongBody.add(Box.createVerticalStrut(10));
            }
        }
        wrongBody.revalidate();
        wrongBody.repaint();
    }

    private void exportWrong() {
        JFileChooser fc = new JFileChooser();
        fc.setSelectedFile(new File(currentBankName + "-错题.docx"));
        fc.setFileFilter(new FileNameExtensionFilter("Word 文档 (*.docx)", "docx"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File f = fc.getSelectedFile();
        if (!f.getName().toLowerCase().endsWith(".docx")) f = new File(f.getParentFile(), f.getName() + ".docx");
        try (FileOutputStream out = new FileOutputStream(f)) {
            var r = app.service().exportWrongQuestions(currentBankId, new ArrayList<>(wrongFilter), out);
            if (r.success) app.toast("已导出 " + r.data + " 道错题至 " + f.getName());
            else app.toastError("导出失败：" + r.message);
        } catch (Exception e) {
            app.toastError("导出失败：" + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ Helpers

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

    private static JPanel topBar(JLabel title, Runnable onBack) {
        JPanel p = new JPanel(new BorderLayout(12, 0));
        p.setBackground(Theme.SURFACE);
        p.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.STROKE),
                BorderFactory.createEmptyBorder(12, 18, 12, 18)));
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        left.setOpaque(false);
        JButton back = new JButton("← 返回");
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

    private static JProgressBar progressBar(int pct) {
        JProgressBar pb = new JProgressBar(0, 100);
        pb.setValue(pct);
        pb.setPreferredSize(new Dimension(0, 7));
        pb.setForeground(Theme.PRIMARY);
        pb.setBackground(new Color(0xED, 0xF0, 0xF5));
        pb.setBorderPainted(false);
        return pb;
    }

    private static JScrollPane scroll(JComponent c) {
        JScrollPane sp = new JScrollPane(c);
        sp.setBorder(null);
        sp.getVerticalScrollBar().setUnitIncrement(16);
        return sp;
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\n", "<br/>");
    }
}
