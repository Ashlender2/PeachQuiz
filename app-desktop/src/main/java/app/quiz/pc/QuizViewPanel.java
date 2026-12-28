package app.quiz.pc;

import app.quiz.core.model.AnswerMode;
import app.quiz.core.model.QuestionStatus;
import app.quiz.core.service.Dto.QuestionDetail;
import app.quiz.core.service.Dto.WrongQuestionView;
import app.quiz.core.util.AnswerUtil;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.BiConsumer;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;

/**
 * Self-contained Quiz screen supporting Practice, Quick, Memorize, and isolated Wrong Book modes.
 */
final class QuizViewPanel extends JPanel {
    private final QuizPcApp app;
    private final BiConsumer<Long, String> onBackToPreview;
    private final Runnable onBackToWrongBook;

    private long bankId;
    private long chapterId;
    private String chapterTitle = "";
    private List<Long> questionIds = new ArrayList<>();
    private final Map<Long, String> isolatedAnswers = new HashMap<>();
    private boolean isolated = false;
    private boolean memorizeMode = false;
    private int currentIndex = 0;
    private QuestionDetail currentDetail;
    private final TreeSet<String> selected = new TreeSet<>();
    private AnswerMode mode;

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

    QuizViewPanel(QuizPcApp app, BiConsumer<Long, String> onBackToPreview, Runnable onBackToWrongBook) {
        this.app = app;
        this.onBackToPreview = onBackToPreview;
        this.onBackToWrongBook = onBackToWrongBook;
        this.mode = app.defaultMode();

        setLayout(new BorderLayout());
        setBackground(Theme.BG);
        buildUi();
        installKeyBindings();
    }

    private void buildUi() {
        JPanel top = HomePanel.topBar(quizHeader, () -> {
            if (isolated) onBackToWrongBook.run();
            else onBackToPreview.accept(chapterId, chapterTitle);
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
        add(north, BorderLayout.NORTH);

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
        meta.setAlignmentX(JComponent.LEFT_ALIGNMENT);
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

        center.add(meta);
        center.add(Box.createVerticalStrut(14));
        center.add(qStem);
        center.add(Box.createVerticalStrut(18));
        center.add(optionsBox);
        center.add(Box.createVerticalStrut(14));
        center.add(btnSubmit);
        center.add(Box.createVerticalStrut(18));
        center.add(resultCard);
        add(HomePanel.scroll(center), BorderLayout.CENTER);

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
                app.service().resetSingleQuestion(bankId, qid);
                loadQuestion(currentIndex);
            }
        });
        JPanel mid = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        mid.setOpaque(false);
        mid.add(btnRedoOne);
        bot.add(btnPrev, BorderLayout.WEST);
        bot.add(mid, BorderLayout.CENTER);
        bot.add(btnNext, BorderLayout.EAST);
        add(bot, BorderLayout.SOUTH);
    }

    boolean openChapter(long bankId, long chapterId, String chapterTitle, long questionId) {
        this.bankId = bankId;
        this.chapterId = chapterId;
        this.chapterTitle = chapterTitle;
        this.isolated = false;
        QuizPcApp.StudyMode sm = app.defaultStudyMode();
        this.memorizeMode = sm == QuizPcApp.StudyMode.MEMORIZE;
        this.mode = sm == QuizPcApp.StudyMode.QUICK ? AnswerMode.QUICK : AnswerMode.PRACTICE;
        this.isolatedAnswers.clear();
        quizHeader.setText(chapterTitle);
        updateModeBtn();

        var res = app.service().listChapterQuestions(bankId, chapterId);
        questionIds = new ArrayList<>();
        currentIndex = 0;
        if (res.success && res.data != null) {
            for (int i = 0; i < res.data.size(); i++) {
                long id = res.data.get(i).id();
                questionIds.add(id);
                if (id == questionId) currentIndex = i;
            }
        }
        if (questionIds.isEmpty()) return false;
        loadQuestion(currentIndex);
        return true;
    }

    boolean openWrongQuiz(long bankId, long startQid, boolean reviewMode, List<WrongQuestionView> scope) {
        if (scope.isEmpty()) {
            app.toast("当前范围内没有错题");
            return false;
        }
        this.bankId = bankId;
        this.isolated = true;
        this.memorizeMode = reviewMode;
        this.isolatedAnswers.clear();
        this.mode = app.defaultMode();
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
        return true;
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

    private void loadQuestion(int idx) {
        currentIndex = idx;
        long qid = questionIds.get(idx);
        boolean needAns = memorizeMode || isolated;
        currentDetail = needAns
                ? app.service().getQuestionForMemorize(bankId, qid).data
                : app.service().getQuestionDetail(bankId, qid).data;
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
                    app.service().submitAnswer(bankId, currentDetail.question().id(), key, AnswerMode.PRACTICE, false);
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
        var sr = app.service().submitAnswer(bankId, currentDetail.question().id(), sb.toString(), mode, true);
        if (sr.success) {
            currentDetail = app.service().getQuestionDetail(bankId, currentDetail.question().id()).data;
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
                @Override public void actionPerformed(ActionEvent e) {
                    if (isShowing() && currentDetail != null && currentDetail.question().options().containsKey(letter)) {
                        onOptionTap(letter);
                    }
                }
            });
        }
        im.put(kb.get(KeyBindings.Action.SUBMIT), "SUBMIT");
        am.put("SUBMIT", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) {
                if (isShowing() && btnSubmit.isVisible() && btnSubmit.isEnabled()) submitSelected();
            }
        });
        im.put(kb.get(KeyBindings.Action.PREV), "PREV");
        am.put("PREV", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) {
                if (isShowing() && currentIndex > 0) loadQuestion(currentIndex - 1);
            }
        });
        im.put(kb.get(KeyBindings.Action.NEXT), "NEXT");
        am.put("NEXT", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) {
                if (isShowing() && currentIndex + 1 < questionIds.size()) loadQuestion(currentIndex + 1);
            }
        });
    }
}
