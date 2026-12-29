package app.quiz.pc;

import app.quiz.core.service.Dto.ChapterInfo;
import app.quiz.core.service.Dto.WrongQuestionView;

import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;

/**
 * Self-contained Wrong Book screen with chapter filter chips, per-question checkboxes,
 * isolated re-drill/review launch, bulk clear, and .docx export.
 */
final class WrongBookPanel extends JPanel {
    @FunctionalInterface
    interface WrongQuizStarter {
        void start(long bankId, long startQid, boolean reviewMode, List<WrongQuestionView> scope);
    }

    private final QuizPcApp app;
    private final BiConsumer<Long, String> onBack;
    private final WrongQuizStarter onStartWrongQuiz;

    private long bankId;
    private String bankName = "";
    private List<WrongQuestionView> currentWrongList = new ArrayList<>();
    private final Set<Long> wrongFilter = new LinkedHashSet<>();
    private final Set<Long> checkedQids = new LinkedHashSet<>();
    private boolean updatingAll = false;

    private final JLabel wrongHeader = new JLabel();
    private final JPanel wrongChips = new JPanel(new WrapLayout(FlowLayout.LEFT, 12, 6));
    private final JCheckBox cbAll = new JCheckBox("全选");
    private final JLabel selCount = new JLabel("未勾选（操作将作用于当前筛选范围内全部错题）");
    private final ScrollablePanel wrongBody = new ScrollablePanel();

    WrongBookPanel(QuizPcApp app, BiConsumer<Long, String> onBack, WrongQuizStarter onStartWrongQuiz) {
        this.app = app;
        this.onBack = onBack;
        this.onStartWrongQuiz = onStartWrongQuiz;

        setLayout(new BorderLayout());
        setBackground(Theme.BG);
        buildUi();
    }

    private void buildUi() {
        JPanel top = HomePanel.topBar(wrongHeader, () -> onBack.accept(bankId, bankName));
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);

        JButton btnClear = new JButton("清除已选错题");
        btnClear.setForeground(Theme.WRONG);
        btnClear.addActionListener(e -> clearSelected());

        JButton btnReset = new JButton("重刷错题");
        btnReset.addActionListener(e -> onStartWrongQuiz.start(bankId, -1, false, actionScope()));

        JButton btnExport = HomePanel.primaryButton("导出 .docx");
        btnExport.addActionListener(e -> PcDialogs.exportWrongDocx(this, app, bankId, bankName, actionScope()));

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
        wrongChips.addComponentListener(new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent e) {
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
        add(north, BorderLayout.NORTH);

        wrongBody.setLayout(new BoxLayout(wrongBody, BoxLayout.Y_AXIS));
        wrongBody.setBackground(Theme.BG);
        wrongBody.setBorder(BorderFactory.createEmptyBorder(18, 24, 24, 24));
        add(HomePanel.scroll(wrongBody), BorderLayout.CENTER);
    }

    void open(long bankId, String bankName) {
        this.bankId = bankId;
        this.bankName = bankName;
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
    }

    /** Return from isolated quiz while keeping chapter filter and checked rows. */
    void refreshKeepingSelection() {
        wrongHeader.setText(bankName + " · 错题本");
        reloadWrongList();
    }

    private void clearSelected() {
        List<WrongQuestionView> scope = actionScope();
        if (scope.isEmpty()) {
            app.toast("当前范围内没有可清除的错题");
            return;
        }
        int ok = JOptionPane.showConfirmDialog(this,
                "确定清除 " + scope.size() + " 道错题吗？（保留主线答题记录）",
                "清除错题", JOptionPane.OK_CANCEL_OPTION);
        if (ok != JOptionPane.OK_OPTION) return;
        List<Long> ids = new ArrayList<>();
        for (WrongQuestionView v : scope) ids.add(v.question().id);
        var r = app.service().clearWrongQuestionsByIds(bankId, ids);
        if (r.success) {
            app.toast("已清除 " + r.data + " 道错题");
            checkedQids.clear();
            refreshKeepingSelection();
        } else {
            app.toastError("清除失败：" + r.message);
        }
    }

    private void reloadWrongList() {
        wrongBody.removeAll();
        var res = app.service().listWrongQuestions(bankId, new ArrayList<>(wrongFilter));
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
                JLabel meta = new JLabel(w.chapterTitle() + " · 第 " + w.question().orderNo
                        + " 题 · 错 " + w.record().wrongCount + " 次（点击复盘）");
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
                WrapTextArea exp = new WrapTextArea("解析：" + w.question().displayExplanation(), Theme.font(Font.PLAIN, 12), Theme.TEXT_SUB);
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
                        onStartWrongQuiz.start(bankId, w.question().id, true, currentWrongList);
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

    private List<WrongQuestionView> actionScope() {
        if (checkedQids.isEmpty()) return currentWrongList;
        List<WrongQuestionView> out = new ArrayList<>();
        for (WrongQuestionView v : currentWrongList) {
            if (checkedQids.contains(v.question().id)) out.add(v);
        }
        return out;
    }
}
