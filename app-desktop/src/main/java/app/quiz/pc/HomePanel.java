package app.quiz.pc;

import app.quiz.core.model.AnswerMode;
import app.quiz.core.model.Bank;
import app.quiz.core.model.QuestionStatus;
import app.quiz.core.service.Dto.ChapterInfo;
import app.quiz.core.service.Dto.QuestionBrief;
import app.quiz.core.service.Dto.QuestionDetail;
import app.quiz.core.service.Dto.Stats;
import app.quiz.core.service.Dto.WrongQuestionView;
import app.quiz.core.util.AnswerUtil;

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
    private String activeCard = "banks";
    private List<Long> questionIds = new ArrayList<>();
    private final java.util.Map<Long, String> isolatedAnswers = new java.util.HashMap<>();
    private boolean isolated = false;
    private boolean memorizeMode = false;
    private List<WrongQuestionView> currentWrongList = new ArrayList<>();
    private int currentIndex = 0;
    private QuestionDetail currentDetail;
    private final TreeSet<String> selected = new TreeSet<>();
    private AnswerMode mode;

    // Views
    private final ScrollablePanel banksBody = new ScrollablePanel();
    private final ScrollablePanel chaptersBody = new ScrollablePanel();
    private final JLabel chaptersHeader = new JLabel();
    private final JPanel previewGrid = new JPanel(new GridLayout(0, 8, 10, 10));
    private final JLabel previewHeader = new JLabel();
    private final JLabel previewSummary = new JLabel();

    // Quiz view components
    private final JLabel quizHeader = new JLabel();
    private final JButton btnSegPractice = new JButton("练习模式");
    private final JButton btnSegQuick = new JButton("快刷模式");
    private final JButton btnSegMemorize = new JButton("背题模式");
    private final JProgressBar quizPb = new JProgressBar(0, 100);
    private final JLabel qBadge = new JLabel();
    private final JLabel qPos = new JLabel();
    private final WrapTextArea qStem = new WrapTextArea();
    private final JPanel optionsBox = new JPanel();
    private final JButton btnSubmit = new JButton("确认提交");
    private final JPanel resultCard = new JPanel() {
        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }
    };
    private final JLabel resultTitle = new JLabel();
    private final WrapTextArea resultAns = new WrapTextArea();
    private final WrapTextArea resultExp = new WrapTextArea();
    private final JButton btnPrev = new JButton("← 上一题");
    private final JButton btnNext = new JButton("下一题 →");
    private final JButton btnRedoOne = new JButton("重刷本题");

    // Wrong book components
    private final JLabel wrongHeader = new JLabel();
    private final JPanel wrongChips = new JPanel(new WrapLayout(FlowLayout.LEFT, 12, 6));
    private final Set<Long> checkedQids = new LinkedHashSet<>();
    private final JCheckBox cbAll = new JCheckBox("全选");
    private final JLabel selCount = new JLabel("未勾选（操作将作用于当前筛选范围内全部错题）");
    private boolean updatingAll = false;
    private final ScrollablePanel wrongBody = new ScrollablePanel();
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
        showCard("banks");
    }

    private void showCard(String name) {
        activeCard = name;
        cards.show(container, name);
    }

    // ------------------------------------------------------------------ Chapters

    private JPanel buildChaptersView() {
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(Theme.BG);

        JPanel top = topBar(chaptersHeader, () -> showBanks());
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        JButton btnSync = new JButton("记录码");
        btnSync.addActionListener(e -> showSyncDialog());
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
        showCard("chapters");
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
        gridWrap.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent e) {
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
        showCard("preview");
    }

    // ------------------------------------------------------------------ Quiz

    private JPanel buildQuizView() {
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(Theme.BG);

        JPanel top = topBar(quizHeader, () -> {
            if (isolated) returnToWrongBook();
            else showPreview(currentChapterId, currentChapterTitle);
        });
        JPanel modeBar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        modeBar.setOpaque(false);
        btnSegPractice.setFocusable(false);
        btnSegQuick.setFocusable(false);
        btnSegMemorize.setFocusable(false);
        btnSegPractice.addActionListener(e -> switchQuizMode(QuizPcApp.StudyMode.PRACTICE));
        btnSegQuick.addActionListener(e -> switchQuizMode(QuizPcApp.StudyMode.QUICK));
        btnSegMemorize.addActionListener(e -> switchQuizMode(QuizPcApp.StudyMode.MEMORIZE));
        modeBar.add(btnSegPractice);
        modeBar.add(btnSegQuick);
        modeBar.add(btnSegMemorize);
        top.add(modeBar, BorderLayout.EAST);

        JPanel north = new JPanel(new BorderLayout());
        north.add(top, BorderLayout.NORTH);
        quizPb.setPreferredSize(new Dimension(0, 4));
        quizPb.setForeground(Theme.PRIMARY);
        quizPb.setBackground(Theme.STROKE);
        quizPb.setBorderPainted(false);
        north.add(quizPb, BorderLayout.SOUTH);
        p.add(north, BorderLayout.NORTH);

        ScrollablePanel center = new ScrollablePanel();
        center.setLayout(new BoxLayout(center, BoxLayout.Y_AXIS));
        center.setBackground(Theme.BG);
        center.setBorder(BorderFactory.createEmptyBorder(22, 28, 24, 28));

        JPanel meta = new JPanel(new BorderLayout()) {
            @Override
            public Dimension getMaximumSize() {
                return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
            }
        };
        meta.setOpaque(false);
        qBadge.setFont(Theme.font(Font.BOLD, 12));
        qBadge.setForeground(Theme.PRIMARY);
        qPos.setFont(Theme.font(Font.PLAIN, 12));
        qPos.setForeground(Theme.TEXT_SUB);
        meta.add(qBadge, BorderLayout.WEST);
        meta.add(qPos, BorderLayout.EAST);

        qStem.setFont(Theme.font(Font.BOLD, 18));
        qStem.setForeground(Theme.TEXT);
        qStem.setAlignmentX(JComponent.LEFT_ALIGNMENT);

        optionsBox.setLayout(new BoxLayout(optionsBox, BoxLayout.Y_AXIS));
        optionsBox.setOpaque(false);
        optionsBox.setAlignmentX(JComponent.LEFT_ALIGNMENT);

        btnPrev.setFocusable(false);
        btnNext.setFocusable(false);
        btnRedoOne.setFocusable(false);
        btnSubmit.setFocusable(false);
        btnSubmit.setBackground(Theme.PRIMARY);
        btnSubmit.setForeground(Color.WHITE);
        btnSubmit.setFont(Theme.font(Font.BOLD, 14));
        btnSubmit.setPreferredSize(new Dimension(160, 42));
        btnSubmit.setMaximumSize(new Dimension(200, 42));
        btnSubmit.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        btnSubmit.addActionListener(e -> submitSelected());

        resultCard.setLayout(new BoxLayout(resultCard, BoxLayout.Y_AXIS));
        resultCard.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        resultTitle.setFont(Theme.font(Font.BOLD, 16));
        resultTitle.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        resultAns.setFont(Theme.font(Font.PLAIN, 14));
        resultAns.setForeground(Theme.TEXT);
        resultAns.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        resultExp.setFont(Theme.font(Font.PLAIN, 14));
        resultExp.setForeground(Theme.TEXT);
        resultExp.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        resultCard.add(resultTitle);
        resultCard.add(Box.createVerticalStrut(6));
        resultCard.add(resultAns);
        resultCard.add(Box.createVerticalStrut(10));
        JLabel el = new JLabel("解析");
        el.setFont(Theme.font(Font.BOLD, 12));
        el.setForeground(Theme.TEXT_SUB);
        el.setAlignmentX(JComponent.LEFT_ALIGNMENT);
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
            if (currentIndex + 1 < questionIds.size()) loadQuestion(currentIndex + 1);
        });
        btnRedoOne.addActionListener(e -> {
            if (currentDetail == null) return;
            long qid = currentDetail.question().id();
            if (isolated) {
                isolatedAnswers.remove(qid);
                selected.clear();
                renderQuiz();
            } else {
                app.service().resetSingleQuestion(currentBankId, qid);
                loadQuestion(currentIndex);
            }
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

    private void switchQuizMode(QuizPcApp.StudyMode target) {
        if (target == QuizPcApp.StudyMode.MEMORIZE) {
            memorizeMode = true;
            if (!isolated) app.setDefaultStudyMode(target);
            else app.toast("已切到背题模式（直看答案解析，不标记完成）");
        } else {
            memorizeMode = false;
            mode = target == QuizPcApp.StudyMode.QUICK ? AnswerMode.QUICK : AnswerMode.PRACTICE;
            if (!isolated) app.setDefaultStudyMode(target);
            else app.toast("当前模式：" + target.label);
        }
        updateModeBtn();
        if (!questionIds.isEmpty()) {
            loadQuestion(currentIndex);
        }
    }

    private void showQuiz(long chapterId, String chapterTitle, long questionId) {
        isolated = false;
        QuizPcApp.StudyMode sm = app.defaultStudyMode();
        memorizeMode = sm == QuizPcApp.StudyMode.MEMORIZE;
        mode = sm == QuizPcApp.StudyMode.QUICK ? AnswerMode.QUICK : AnswerMode.PRACTICE;
        isolatedAnswers.clear();
        currentChapterId = chapterId;
        currentChapterTitle = chapterTitle;
        quizHeader.setText(chapterTitle);
        updateModeBtn();
        var res = app.service().listChapterQuestions(currentBankId, chapterId);
        questionIds = new ArrayList<>();
        currentIndex = 0;
        if (res.success && res.data != null) {
            for (int i = 0; i < res.data.size(); i++) {
                long id = res.data.get(i).id();
                questionIds.add(id);
                if (id == questionId) currentIndex = i;
            }
        }
        if (questionIds.isEmpty()) return;
        loadQuestion(currentIndex);
        showCard("quiz");
        requestFocusInWindow();
    }

    private void showIsolatedWrongQuiz(long startQid, boolean reviewMode, List<WrongQuestionView> scope) {
        if (scope.isEmpty()) {
            app.toast("当前范围内没有错题");
            return;
        }
        isolated = true;
        memorizeMode = reviewMode;
        isolatedAnswers.clear();
        mode = app.defaultMode();
        quizHeader.setText(reviewMode ? "错题复盘" : "独立错题练习");
        updateModeBtn();
        questionIds = new ArrayList<>();
        currentIndex = 0;
        for (int i = 0; i < scope.size(); i++) {
            long id = scope.get(i).question().id;
            questionIds.add(id);
            if (id == startQid) currentIndex = i;
        }
        loadQuestion(currentIndex);
        showCard("quiz");
        requestFocusInWindow();
    }

    private void loadQuestion(int idx) {
        currentIndex = idx;
        long qid = questionIds.get(idx);
        boolean needAns = memorizeMode || isolated;
        currentDetail = needAns
                ? app.service().getQuestionForMemorize(currentBankId, qid).data
                : app.service().getQuestionDetail(currentBankId, qid).data;
        selected.clear();
        renderQuiz();
    }

    private boolean isShowingAnswer() {
        if (currentDetail == null) return false;
        if (memorizeMode) return true;
        if (isolated) return isolatedAnswers.containsKey(currentDetail.question().id());
        return currentDetail.status() == QuestionStatus.DONE;
    }

    private void renderQuiz() {
        if (currentDetail == null) return;
        var q = currentDetail.question();
        boolean showAns = isShowingAnswer();
        boolean mainDone = currentDetail.status() == QuestionStatus.DONE;
        String statusText;
        if (isolated) statusText = "独立错题练习";
        else if (memorizeMode) statusText = mainDone ? "已完成 · 背题浏览" : "未完成 · 背题浏览";
        else statusText = mainDone ? "已完成" : "未完成";
        qBadge.setText((q.multiple() ? "多选题" : "单选题") + " · " + statusText);
        qPos.setText((currentIndex + 1) + " / " + questionIds.size());
        quizPb.setValue(questionIds.isEmpty() ? 0 : Math.round((currentIndex + 1) * 100f / questionIds.size()));
        qStem.setText(q.orderNo() + ". " + q.stem());

        btnPrev.setEnabled(currentIndex > 0);
        btnNext.setEnabled(currentIndex + 1 < questionIds.size());
        boolean canRedo = isolated ? isolatedAnswers.containsKey(q.id()) : (!memorizeMode && mainDone);
        btnRedoOne.setVisible(canRedo);

        renderOptions(showAns);
        updateSubmitBtn(showAns);

        resultCard.setVisible(showAns);
        if (showAns) {
            String userAns = isolated ? isolatedAnswers.get(q.id()) : currentDetail.userAnswer();
            if (memorizeMode && (!isolated || userAns == null)) {
                resultCard.setBackground(Theme.PRIMARY_BG);
                resultCard.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(Theme.PRIMARY, 1, true),
                        BorderFactory.createEmptyBorder(14, 18, 14, 18)));
                resultTitle.setText("背题模式 · 参考答案");
                resultTitle.setForeground(Theme.PRIMARY);
                resultAns.setText("正确答案：" + currentDetail.correctAnswer()
                        + (userAns != null ? "    上次作答：" + userAns : ""));
            } else {
                boolean ok = AnswerUtil.normalize(userAns).equals(currentDetail.correctAnswer());
                resultCard.setBackground(ok ? Theme.CORRECT_BG : Theme.WRONG_BG);
                resultCard.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(ok ? Theme.CORRECT_STROKE : Theme.WRONG_STROKE, 1, true),
                        BorderFactory.createEmptyBorder(14, 18, 14, 18)));
                resultTitle.setText(ok ? "回答正确" : "回答错误");
                resultTitle.setForeground(ok ? Theme.CORRECT : Theme.WRONG);
                resultAns.setText("你的答案：" + userAns + "    正确答案：" + currentDetail.correctAnswer());
            }
            resultExp.setText(currentDetail.explanation());
        }
        revalidate();
        repaint();
    }

    private void renderOptions(boolean showAns) {
        optionsBox.removeAll();
        var q = currentDetail.question();
        String correct = showAns && currentDetail.correctAnswer() != null ? currentDetail.correctAnswer() : "";
        String user = showAns ? (isolated ? isolatedAnswers.get(q.id()) : currentDetail.userAnswer()) : null;
        if (user == null) user = "";

        for (Map.Entry<String, String> e : q.options().entrySet()) {
            String key = e.getKey();
            JPanel row = new JPanel(new BorderLayout(12, 0)) {
                @Override
                public Dimension getMaximumSize() {
                    return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
                }
            };
            row.setAlignmentX(JComponent.LEFT_ALIGNMENT);

            Color bg = Theme.SURFACE, border = Theme.STROKE, keyColor = Theme.TEXT_SUB;
            if (showAns) {
                if (correct.contains(key)) {
                    bg = Theme.CORRECT_BG; border = Theme.CORRECT; keyColor = Theme.CORRECT;
                } else if (!memorizeMode && user.contains(key)) {
                    bg = Theme.WRONG_BG; border = Theme.WRONG; keyColor = Theme.WRONG;
                }
            } else if (selected.contains(key)) {
                bg = Theme.PRIMARY_BG; border = Theme.PRIMARY; keyColor = Theme.PRIMARY;
            }
            row.setBackground(bg);
            row.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(border, selected.contains(key) || showAns ? 2 : 1, true),
                    BorderFactory.createEmptyBorder(12, 16, 12, 16)));

            JLabel k = new JLabel(key);
            k.setFont(Theme.font(Font.BOLD, 15));
            k.setForeground(keyColor);
            k.setVerticalAlignment(JLabel.TOP);
            k.setPreferredSize(new Dimension(24, 24));
            WrapTextArea t = new WrapTextArea(e.getValue(), Theme.font(Font.PLAIN, 15), Theme.TEXT);
            row.add(k, BorderLayout.WEST);
            row.add(t, BorderLayout.CENTER);
            if (!showAns) {
                Cursor hand = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR);
                row.setCursor(hand);
                t.setCursor(hand);
                MouseAdapter click = new MouseAdapter() {
                    @Override public void mouseClicked(MouseEvent ev) {
                        onOptionTap(key);
                    }
                };
                row.addMouseListener(click);
                t.addMouseListener(click);
            }
            optionsBox.add(row);
            optionsBox.add(Box.createVerticalStrut(10));
        }
        optionsBox.revalidate();
        optionsBox.repaint();
    }

    private void onOptionTap(String key) {
        if (currentDetail == null || isShowingAnswer()) return;
        if (currentDetail.question().multiple()) {
            if (selected.contains(key)) selected.remove(key);
            else selected.add(key);
            renderOptions(false);
            updateSubmitBtn(false);
        } else {
            selected.clear();
            selected.add(key);
            if (mode == AnswerMode.QUICK) {
                submitSelected();
            } else {
                renderOptions(false);
                updateSubmitBtn(false);
                if (!isolated) {
                    app.service().submitAnswer(currentBankId, currentDetail.question().id(), key, AnswerMode.PRACTICE, false);
                }
            }
        }
    }

    private void submitSelected() {
        if (currentDetail == null || selected.isEmpty()) return;
        StringBuilder sb = new StringBuilder();
        for (String s : selected) sb.append(s);
        if (isolated) {
            isolatedAnswers.put(currentDetail.question().id(), AnswerUtil.normalize(sb.toString()));
            renderQuiz();
            return;
        }
        var sr = app.service().submitAnswer(currentBankId, currentDetail.question().id(), sb.toString(), mode, true);
        if (sr.success) {
            currentDetail = app.service().getQuestionDetail(currentBankId, currentDetail.question().id()).data;
            renderQuiz();
        }
    }

    private void updateModeBtn() {
        styleSegButton(btnSegPractice, !memorizeMode && mode == AnswerMode.PRACTICE);
        styleSegButton(btnSegQuick, !memorizeMode && mode == AnswerMode.QUICK);
        styleSegButton(btnSegMemorize, memorizeMode);
    }

    private static void styleSegButton(JButton b, boolean active) {
        b.setBackground(active ? Theme.PRIMARY : Theme.SURFACE);
        b.setForeground(active ? Color.WHITE : Theme.TEXT);
        b.setFont(Theme.font(active ? Font.BOLD : Font.PLAIN, 13));
    }

    private void updateSubmitBtn(boolean showAns) {
        if (currentDetail == null || showAns) {
            btnSubmit.setVisible(false);
            return;
        }
        btnSubmit.setVisible(mode == AnswerMode.PRACTICE || currentDetail.question().multiple());
        btnSubmit.setEnabled(!selected.isEmpty());
    }

    private boolean isQuizActive() {
        return isShowing() && "quiz".equals(activeCard);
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
                    if (isQuizActive() && currentDetail != null && currentDetail.question().options().containsKey(letter)) {
                        onOptionTap(letter);
                    }
                }
            });
        }
        im.put(kb.get(KeyBindings.Action.SUBMIT), "SUBMIT");
        am.put("SUBMIT", new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) {
                if (isQuizActive() && btnSubmit.isVisible() && btnSubmit.isEnabled()) submitSelected();
            }
        });
        im.put(kb.get(KeyBindings.Action.PREV), "PREV");
        am.put("PREV", new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) {
                if (isQuizActive() && currentIndex > 0) loadQuestion(currentIndex - 1);
            }
        });
        im.put(kb.get(KeyBindings.Action.NEXT), "NEXT");
        am.put("NEXT", new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) {
                if (isQuizActive() && currentIndex + 1 < questionIds.size()) loadQuestion(currentIndex + 1);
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
        JButton btnClear = new JButton("清除已选错题");
        btnClear.setForeground(Theme.WRONG);
        btnClear.addActionListener(e -> {
            List<WrongQuestionView> scope = actionScope();
            if (scope.isEmpty()) {
                app.toast("当前范围内没有可清除的错题");
                return;
            }
            int ok = JOptionPane.showConfirmDialog(this,
                    "确定清除 " + scope.size() + " 道错题吗？（保留主线答题记录）",
                    "清除错题", JOptionPane.OK_CANCEL_OPTION);
            if (ok == JOptionPane.OK_OPTION) {
                List<Long> ids = new ArrayList<>();
                for (WrongQuestionView v : scope) ids.add(v.question().id);
                var r = app.service().clearWrongQuestionsByIds(currentBankId, ids);
                if (r.success) {
                    app.toast("已清除 " + r.data + " 道错题");
                    checkedQids.clear();
                    returnToWrongBook();
                } else {
                    app.toastError("清除失败：" + r.message);
                }
            }
        });
        JButton btnReset = new JButton("重刷错题");
        btnReset.addActionListener(e -> showIsolatedWrongQuiz(-1, false, actionScope()));
        JButton btnExport = primaryButton("导出 .docx");
        btnExport.addActionListener(e -> exportWrong());
        actions.add(btnClear);
        actions.add(btnReset);
        actions.add(btnExport);
        top.add(actions, BorderLayout.EAST);

        JPanel north = new JPanel(new BorderLayout());
        north.add(top, BorderLayout.NORTH);
        wrongChips.setBackground(Theme.SURFACE);
        wrongChips.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.STROKE),
                BorderFactory.createEmptyBorder(6, 20, 8, 20)));
        wrongChips.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent e) {
                wrongChips.revalidate();
            }
        });
        JPanel selBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 14, 6));
        selBar.setBackground(Theme.SURFACE);
        selBar.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.STROKE));
        cbAll.setOpaque(false);
        cbAll.setFont(Theme.font(Font.BOLD, 13));
        cbAll.addActionListener(e -> {
            if (updatingAll) return;
            checkedQids.clear();
            if (cbAll.isSelected()) {
                for (WrongQuestionView v : currentWrongList) checkedQids.add(v.question().id);
            }
            reloadWrongList();
        });
        selCount.setFont(Theme.font(Font.PLAIN, 12));
        selCount.setForeground(Theme.TEXT_SUB);
        selBar.add(cbAll);
        selBar.add(selCount);
        JPanel sub = new JPanel(new BorderLayout());
        sub.add(wrongChips, BorderLayout.NORTH);
        sub.add(selBar, BorderLayout.SOUTH);
        north.add(sub, BorderLayout.SOUTH);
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
        checkedQids.clear();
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
                    checkedQids.clear();
                    reloadWrongList();
                });
                wrongChips.add(cb);
            }
        }
        reloadWrongList();
        showCard("wrong");
    }

    private void reloadWrongList() {
        wrongBody.removeAll();
        var res = app.service().listWrongQuestions(currentBankId, new ArrayList<>(wrongFilter));
        currentWrongList = res.success && res.data != null ? res.data : List.of();
        Set<Long> alive = new LinkedHashSet<>();
        for (WrongQuestionView v : currentWrongList) alive.add(v.question().id);
        checkedQids.retainAll(alive);
        if (currentWrongList.isEmpty()) {
            JLabel empty = new JLabel("当前筛选范围内没有错题");
            empty.setFont(Theme.font(Font.PLAIN, 14));
            empty.setForeground(Theme.TEXT_SUB);
            wrongBody.add(empty);
        } else {
            for (WrongQuestionView w : currentWrongList) {
                JPanel c = Theme.card();
                c.setLayout(new BoxLayout(c, BoxLayout.Y_AXIS));
                Cursor hand = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR);
                c.setCursor(hand);
                JLabel meta = new JLabel(w.chapterTitle() + " · 第 " + w.question().orderNo + " 题 · 错 " + w.record().wrongCount + " 次（点击复盘）");
                meta.setFont(Theme.font(Font.PLAIN, 12));
                meta.setForeground(Theme.WRONG);
                meta.setAlignmentX(JComponent.LEFT_ALIGNMENT);
                WrapTextArea stem = new WrapTextArea(w.question().stem, Theme.font(Font.BOLD, 14), Theme.TEXT);
                stem.setAlignmentX(JComponent.LEFT_ALIGNMENT);
                stem.setCursor(hand);
                JLabel ans = new JLabel("答案：" + w.question().answer + "（上次选 " + w.record().lastUserAnswer + "）");
                ans.setFont(Theme.font(Font.PLAIN, 13));
                ans.setForeground(Theme.CORRECT);
                ans.setAlignmentX(JComponent.LEFT_ALIGNMENT);
                WrapTextArea exp = new WrapTextArea("解析：" + w.question().explanation, Theme.font(Font.PLAIN, 12), Theme.TEXT_SUB);
                exp.setAlignmentX(JComponent.LEFT_ALIGNMENT);
                exp.setCursor(hand);
                c.add(meta);
                c.add(Box.createVerticalStrut(6));
                c.add(stem);
                c.add(Box.createVerticalStrut(6));
                c.add(ans);
                c.add(Box.createVerticalStrut(4));
                c.add(exp);
                MouseAdapter openReview = new MouseAdapter() {
                    @Override public void mouseClicked(MouseEvent e) {
                        showIsolatedWrongQuiz(w.question().id, true, currentWrongList);
                    }
                };
                c.addMouseListener(openReview);
                stem.addMouseListener(openReview);
                exp.addMouseListener(openReview);
                JCheckBox cb = new JCheckBox();
                cb.setOpaque(false);
                cb.setSelected(checkedQids.contains(w.question().id));
                cb.setToolTipText("勾选后，清除 / 重刷 / 导出只作用于已勾选的错题");
                cb.addActionListener(e -> {
                    long id = w.question().id;
                    if (cb.isSelected()) checkedQids.add(id);
                    else checkedQids.remove(id);
                    updateSelectionLabel();
                });
                JPanel row = new JPanel(new BorderLayout(6, 0)) {
                    @Override
                    public Dimension getMaximumSize() {
                        return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
                    }
                };
                row.setOpaque(false);
                row.add(cb, BorderLayout.WEST);
                row.add(c, BorderLayout.CENTER);
                wrongBody.add(row);
                wrongBody.add(Box.createVerticalStrut(10));
            }
        }
        updateSelectionLabel();
        wrongBody.revalidate();
        wrongBody.repaint();
    }

    private void updateSelectionLabel() {
        updatingAll = true;
        cbAll.setSelected(!currentWrongList.isEmpty() && checkedQids.size() == currentWrongList.size());
        updatingAll = false;
        selCount.setText(checkedQids.isEmpty()
                ? "未勾选（操作将作用于当前筛选范围内全部 " + currentWrongList.size() + " 道错题）"
                : "已勾选 " + checkedQids.size() + " / " + currentWrongList.size() + " 题");
    }

    /** Checked questions if any are checked, otherwise every question in the current chapter filter. */
    private List<WrongQuestionView> actionScope() {
        if (checkedQids.isEmpty()) return currentWrongList;
        List<WrongQuestionView> out = new ArrayList<>();
        for (WrongQuestionView v : currentWrongList) {
            if (checkedQids.contains(v.question().id)) out.add(v);
        }
        return out;
    }

    /** Back from an isolated quiz: keep chapter filter and checked rows. */
    private void returnToWrongBook() {
        wrongHeader.setText(currentBankName + " · 错题本");
        reloadWrongList();
        showCard("wrong");
    }

    private void showSyncDialog() {
        Object[] opts = {"导出记录码（SHA256 校验）", "导入记录码同步进度", "取消"};
        int pick = JOptionPane.showOptionDialog(this, "选择记录码操作：", "进度记录码同步",
                JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, opts, opts[0]);
        if (pick == 0) {
            var res = app.service().exportProgressCode(currentBankId);
            if (!res.success || res.data == null) {
                app.toastError("导出失败：" + res.message);
                return;
            }
            javax.swing.JDialog dlg = new javax.swing.JDialog(
                    javax.swing.SwingUtilities.getWindowAncestor(this), "导出记录码（SHA256 校验）");
            dlg.setSize(600, 320);
            dlg.setLocationRelativeTo(this);
            dlg.setLayout(new BorderLayout());
            JTextArea area = new JTextArea(res.data);
            area.setEditable(false);
            area.setLineWrap(true);
            area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
            area.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
            dlg.add(new JScrollPane(area), BorderLayout.CENTER);
            JPanel bot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
            JButton copy = primaryButton("复制全部");
            copy.addActionListener(e -> {
                java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()
                        .setContents(new java.awt.datatransfer.StringSelection(res.data), null);
                app.toast("已复制记录码到剪贴板");
            });
            JButton close = new JButton("关闭");
            close.addActionListener(e -> dlg.dispose());
            bot.add(copy);
            bot.add(close);
            dlg.add(bot, BorderLayout.SOUTH);
            dlg.setVisible(true);
        } else if (pick == 1) {
            JTextArea area = new JTextArea(6, 42);
            area.setLineWrap(true);
            area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
            int ok = JOptionPane.showConfirmDialog(this, new JScrollPane(area),
                    "粘贴 PQ1:... 记录码以同步进度", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (ok == JOptionPane.OK_OPTION) {
                var sr = app.service().importProgressCode(currentBankId, area.getText());
                if (sr.success && sr.data != null) {
                    app.toast("同步完成：更新 " + sr.data.updatedCount() + " 题，错题 " + sr.data.wrongSyncedCount() + " 题"
                            + (sr.data.unmatchedCount() > 0 ? "，未匹配 " + sr.data.unmatchedCount() : ""));
                    showBank(currentBankId, currentBankName);
                } else {
                    app.toastError("同步失败：" + sr.message);
                }
            }
        }
    }

    private void exportWrong() {
        JFileChooser fc = new JFileChooser();
        fc.setSelectedFile(new File(currentBankName + "-错题.docx"));
        fc.setFileFilter(new FileNameExtensionFilter("Word 文档 (*.docx)", "docx"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File f = fc.getSelectedFile();
        if (!f.getName().toLowerCase().endsWith(".docx")) f = new File(f.getParentFile(), f.getName() + ".docx");
        try (FileOutputStream out = new FileOutputStream(f)) {
            List<Long> ids = new ArrayList<>();
            for (WrongQuestionView v : actionScope()) ids.add(v.question().id);
            var r = app.service().exportWrongQuestionsByIds(currentBankId, ids, out);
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
