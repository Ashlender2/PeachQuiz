package app.quiz.pc;

import app.quiz.core.model.Bank;
import app.quiz.core.service.Dto.Stats;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

public class ProfilePanel extends JPanel {
    private final QuizPcApp app;
    private final JLabel statDone = new JLabel("0");
    private final JLabel statAcc = new JLabel("—");
    private final JLabel statWrong = new JLabel("0");
    private final JRadioButton rbPractice = new JRadioButton("练习模式（确认批改）");
    private final JRadioButton rbQuick = new JRadioButton("快刷模式（选完即批）");
    private final JRadioButton rbMemorize = new JRadioButton("背题模式（直看答案，不标记完成）");
    private final JPanel bankList = new JPanel();
    private final JPanel keyList = new JPanel();

    public ProfilePanel(QuizPcApp app) {
        this.app = app;
        setLayout(new BorderLayout());
        setBackground(Theme.BG);
        add(HomePanel.pageHeader("个人中心", "学习数据保存在本机 %USERPROFILE%\\.quiz-app\\quiz.db"), BorderLayout.NORTH);

        ScrollablePanel body = new ScrollablePanel();
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setBackground(Theme.BG);
        body.setBorder(BorderFactory.createEmptyBorder(22, 24, 24, 24));

        // Stats row
        JPanel stats = new JPanel(new GridLayout(1, 3, 14, 0)) {
            @Override
            public Dimension getMaximumSize() {
                return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
            }
        };
        stats.setOpaque(false);
        stats.setAlignmentX(LEFT_ALIGNMENT);
        stats.add(statCard("已刷题", statDone, Theme.PRIMARY));
        stats.add(statCard("正确率", statAcc, Theme.CORRECT));
        stats.add(statCard("待订正错题", statWrong, Theme.WRONG));

        // Mode card
        JPanel modeCard = Theme.card();
        modeCard.setLayout(new WrapLayout(FlowLayout.LEFT, 16, 6));
        modeCard.setAlignmentX(LEFT_ALIGNMENT);
        JLabel ml = new JLabel("默认刷题模式：");
        ml.setFont(Theme.font(Font.BOLD, 14));
        ButtonGroup bg = new ButtonGroup();
        bg.add(rbPractice);
        bg.add(rbQuick);
        bg.add(rbMemorize);
        rbPractice.setOpaque(false);
        rbQuick.setOpaque(false);
        rbMemorize.setOpaque(false);
        rbPractice.addActionListener(e -> app.setDefaultStudyMode(QuizPcApp.StudyMode.PRACTICE));
        rbQuick.addActionListener(e -> app.setDefaultStudyMode(QuizPcApp.StudyMode.QUICK));
        rbMemorize.addActionListener(e -> app.setDefaultStudyMode(QuizPcApp.StudyMode.MEMORIZE));
        modeCard.add(ml);
        modeCard.add(rbPractice);
        modeCard.add(rbQuick);
        modeCard.add(rbMemorize);

        // Manage banks
        JPanel manage = Theme.card();
        manage.setLayout(new BoxLayout(manage, BoxLayout.Y_AXIS));
        manage.setAlignmentX(LEFT_ALIGNMENT);
        JLabel mt = new JLabel("题库管理");
        mt.setFont(Theme.font(Font.BOLD, 15));
        mt.setAlignmentX(LEFT_ALIGNMENT);
        bankList.setLayout(new BoxLayout(bankList, BoxLayout.Y_AXIS));
        bankList.setOpaque(false);
        bankList.setAlignmentX(LEFT_ALIGNMENT);
        manage.add(mt);
        manage.add(Box.createVerticalStrut(10));
        manage.add(bankList);

        // Keybindings card
        JPanel keysCard = Theme.card();
        keysCard.setLayout(new BoxLayout(keysCard, BoxLayout.Y_AXIS));
        keysCard.setAlignmentX(LEFT_ALIGNMENT);
        JPanel kh = new JPanel(new BorderLayout());
        kh.setOpaque(false);
        kh.setAlignmentX(LEFT_ALIGNMENT);
        JLabel kt = new JLabel("快捷键绑定（刷题界面生效）");
        kt.setFont(Theme.font(Font.BOLD, 15));
        JButton resetKeys = new JButton("恢复默认");
        resetKeys.addActionListener(e -> {
            app.keyBindings().resetDefaults();
            app.refreshKeyBindings();
            refreshKeys();
            app.toast("已恢复默认快捷键");
        });
        kh.add(kt, BorderLayout.WEST);
        kh.add(resetKeys, BorderLayout.EAST);
        keyList.setLayout(new GridLayout(0, 2, 16, 8));
        keyList.setOpaque(false);
        keyList.setAlignmentX(LEFT_ALIGNMENT);
        keysCard.add(kh);
        keysCard.add(Box.createVerticalStrut(10));
        keysCard.add(keyList);

        body.add(stats);
        body.add(Box.createVerticalStrut(16));
        body.add(modeCard);
        body.add(Box.createVerticalStrut(16));
        body.add(keysCard);
        body.add(Box.createVerticalStrut(16));
        body.add(manage);
        JScrollPane sp = new JScrollPane(body);
        sp.setBorder(null);
        sp.getVerticalScrollBar().setUnitIncrement(16);
        add(sp, BorderLayout.CENTER);
    }

    private void refreshKeys() {
        keyList.removeAll();
        KeyBindings kb = app.keyBindings();
        for (KeyBindings.Action a : KeyBindings.Action.values()) {
            JPanel row = new JPanel(new BorderLayout(8, 0));
            row.setOpaque(false);
            JLabel lbl = new JLabel(a.label);
            lbl.setFont(Theme.font(Font.PLAIN, 13));
            JButton btn = new JButton(KeyBindings.display(kb.get(a)));
            btn.setFont(Theme.font(Font.BOLD, 12));
            btn.setPreferredSize(new Dimension(110, 30));
            btn.addActionListener(e -> captureKey(a));
            row.add(lbl, BorderLayout.WEST);
            row.add(btn, BorderLayout.EAST);
            keyList.add(row);
        }
        keyList.revalidate();
        keyList.repaint();
    }

    private void captureKey(KeyBindings.Action action) {
        JDialog dlg = new JDialog(SwingUtilities.getWindowAncestor(this), "绑定快捷键",
                Dialog.ModalityType.APPLICATION_MODAL);
        dlg.setSize(320, 150);
        dlg.setLocationRelativeTo(this);
        dlg.setLayout(new BorderLayout());
        JLabel tip = new JLabel("<html><center>请按下要绑定给「" + action.label + "」的按键<br/>(按 Esc 取消)</center></html>",
                JLabel.CENTER);
        tip.setFont(Theme.font(Font.PLAIN, 14));
        dlg.add(tip, BorderLayout.CENTER);
        dlg.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                int code = e.getKeyCode();
                if (code == KeyEvent.VK_ESCAPE) {
                    dlg.dispose();
                    return;
                }
                if (code == KeyEvent.VK_SHIFT || code == KeyEvent.VK_CONTROL
                        || code == KeyEvent.VK_ALT || code == KeyEvent.VK_META) {
                    return;
                }
                KeyStroke ks = KeyStroke.getKeyStroke(code, e.getModifiersEx());
                app.keyBindings().set(action, ks);
                app.refreshKeyBindings();
                refreshKeys();
                app.toast("已将「" + action.label + "」绑定为 " + KeyBindings.display(ks));
                dlg.dispose();
            }
        });
        dlg.setFocusable(true);
        dlg.setVisible(true);
    }

    private static JPanel statCard(String label, JLabel value, Color color) {
        JPanel p = Theme.card();
        p.setLayout(new GridLayout(2, 1, 0, 4));
        value.setFont(Theme.font(Font.BOLD, 24));
        value.setForeground(color);
        value.setHorizontalAlignment(JLabel.CENTER);
        JLabel l = new JLabel(label, JLabel.CENTER);
        l.setFont(Theme.font(Font.PLAIN, 12));
        l.setForeground(Theme.TEXT_SUB);
        p.add(value);
        p.add(l);
        return p;
    }

    public void refresh() {
        Stats st = app.service().getStats(null).data;
        if (st == null) st = new Stats(0, 0, 0, 0);
        statDone.setText(String.valueOf(st.done()));
        statAcc.setText(st.done() == 0 ? "—" : Math.round(st.correct() * 100f / st.done()) + "%");
        statWrong.setText(String.valueOf(st.wrong()));

        QuizPcApp.StudyMode sm = app.defaultStudyMode();
        rbPractice.setSelected(sm == QuizPcApp.StudyMode.PRACTICE);
        rbQuick.setSelected(sm == QuizPcApp.StudyMode.QUICK);
        rbMemorize.setSelected(sm == QuizPcApp.StudyMode.MEMORIZE);
        refreshKeys();

        bankList.removeAll();
        List<Bank> banks = app.service().listBanks().data;
        if (banks == null || banks.isEmpty()) {
            JLabel empty = new JLabel("暂无已导入题库");
            empty.setForeground(Theme.TEXT_MUTED);
            bankList.add(empty);
        } else {
            for (Bank b : banks) {
                JPanel row = new JPanel(new BorderLayout());
                row.setOpaque(false);
                row.setBorder(BorderFactory.createEmptyBorder(6, 0, 6, 0));
                row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
                JLabel info = new JLabel(b.name + "（" + b.questionCount + " 题）");
                info.setFont(Theme.font(Font.PLAIN, 14));
                JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
                right.setOpaque(false);
                JButton rename = new JButton("重命名");
                rename.addActionListener(e -> {
                    Object input = JOptionPane.showInputDialog(this, "请输入新的题库名称：",
                            "重命名题库", JOptionPane.PLAIN_MESSAGE, null, null, b.name);
                    if (input == null) return;
                    String newName = input.toString().trim();
                    if (newName.isEmpty()) {
                        app.toastError("题库名称不能为空");
                        return;
                    }
                    var r = app.service().renameBank(b.id, newName);
                    if (r.success) {
                        app.toast("已重命名为「" + newName + "」");
                        refresh();
                    } else {
                        app.toastError("重命名失败：" + r.message);
                    }
                });
                JButton wrong = new JButton("错题本");
                wrong.addActionListener(e -> app.openWrongBook(b.id, b.name));
                JButton del = new JButton("删除");
                del.setForeground(Theme.WRONG);
                del.addActionListener(e -> {
                    int ok = JOptionPane.showConfirmDialog(this,
                            "确定删除「" + b.name + "」及其全部答题记录与错题吗？",
                            "删除题库", JOptionPane.OK_CANCEL_OPTION);
                    if (ok == JOptionPane.OK_OPTION) {
                        app.service().deleteBank(b.id);
                        app.toast("已删除「" + b.name + "」");
                        refresh();
                    }
                });
                right.add(rename);
                right.add(wrong);
                right.add(del);
                row.add(info, BorderLayout.WEST);
                row.add(right, BorderLayout.EAST);
                bankList.add(row);
            }
        }
        bankList.revalidate();
        bankList.repaint();
    }
}
