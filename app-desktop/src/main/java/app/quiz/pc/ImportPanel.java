package app.quiz.pc;

import app.quiz.core.parser.ParsedBank;
import app.quiz.core.service.Dto.ImportResult;
import app.quiz.core.service.Result;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.filechooser.FileNameExtensionFilter;

public class ImportPanel extends JPanel {
    private final QuizPcApp app;
    private final JTextField nameField = new JTextField();
    private final JLabel pickedLabel = new JLabel("尚未选择文件");
    private final JButton btnImport = HomePanel.primaryButton("开始导入");
    private final JPanel resultCard = Theme.card();
    private final JLabel resultTitle = new JLabel();
    private final JTextArea resultErrors = new JTextArea();
    private final JButton btnOpen = new JButton("立即打开题库");
    private final JButton btnDebug = new JButton("错误详情 / Debug");

    private File pickedFile;
    private long lastBankId;
    private String lastBankName;
    private String lastDebugText = "";

    public ImportPanel(QuizPcApp app) {
        this.app = app;
        setLayout(new BorderLayout());
        setBackground(Theme.BG);
        add(HomePanel.pageHeader("导入题库", "纯离线解析 .docx Word 文件"), BorderLayout.NORTH);

        ScrollablePanel body = new ScrollablePanel();
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setBackground(Theme.BG);
        body.setBorder(BorderFactory.createEmptyBorder(22, 24, 24, 24));

        JPanel card = Theme.card();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setAlignmentX(LEFT_ALIGNMENT);

        JLabel nl = new JLabel("题库名称");
        nl.setFont(Theme.font(Font.BOLD, 13));
        nameField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        nameField.setFont(Theme.font(Font.PLAIN, 14));

        pickedLabel.setFont(Theme.font(Font.PLAIN, 13));
        pickedLabel.setForeground(Theme.TEXT_SUB);

        JPanel btns = new JPanel(new WrapLayout(FlowLayout.LEFT, 10, 6));
        btns.setOpaque(false);
        btns.setAlignmentX(LEFT_ALIGNMENT);
        JButton btnPick = new JButton("选择 .docx 文件");
        btnPick.addActionListener(e -> pickFile());
        btnImport.setEnabled(false);
        btnImport.addActionListener(e -> doImportFile());
        JButton btnSample = new JButton("导入内置示例题库（3章9题）");
        btnSample.addActionListener(e -> doImportSample());
        btns.add(btnPick);
        btns.add(btnImport);
        btns.add(btnSample);

        nl.setAlignmentX(LEFT_ALIGNMENT);
        nameField.setAlignmentX(LEFT_ALIGNMENT);
        pickedLabel.setAlignmentX(LEFT_ALIGNMENT);
        card.add(nl);
        card.add(Box.createVerticalStrut(6));
        card.add(nameField);
        card.add(Box.createVerticalStrut(12));
        card.add(pickedLabel);
        card.add(Box.createVerticalStrut(14));
        card.add(btns);

        // Result card
        resultCard.setLayout(new BoxLayout(resultCard, BoxLayout.Y_AXIS));
        resultCard.setAlignmentX(LEFT_ALIGNMENT);
        resultCard.setVisible(false);
        resultTitle.setFont(Theme.font(Font.BOLD, 15));
        resultErrors.setEditable(false);
        resultErrors.setOpaque(false);
        resultErrors.setLineWrap(true);
        resultErrors.setWrapStyleWord(true);
        resultErrors.setFont(Theme.font(Font.PLAIN, 12));
        resultErrors.setForeground(Theme.TEXT_SUB);
        btnOpen.setAlignmentX(LEFT_ALIGNMENT);
        btnOpen.addActionListener(e -> app.openBank(lastBankId, lastBankName));
        btnDebug.addActionListener(e -> showDebugDialog());
        JPanel resBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        resBtns.setOpaque(false);
        resBtns.setAlignmentX(LEFT_ALIGNMENT);
        resBtns.add(btnOpen);
        resBtns.add(btnDebug);
        resultTitle.setAlignmentX(LEFT_ALIGNMENT);
        resultErrors.setAlignmentX(LEFT_ALIGNMENT);
        resultCard.add(resultTitle);
        resultCard.add(Box.createVerticalStrut(8));
        resultCard.add(resultErrors);
        resultCard.add(Box.createVerticalStrut(10));
        resultCard.add(resBtns);

        body.add(card);
        body.add(Box.createVerticalStrut(16));
        body.add(resultCard);
        JScrollPane sp = new JScrollPane(body);
        sp.setBorder(null);
        sp.getVerticalScrollBar().setUnitIncrement(20);
        add(sp, BorderLayout.CENTER);
    }

    private void pickFile() {
        JFileChooser fc = new JFileChooser();
        fc.setFileFilter(new FileNameExtensionFilter("Word 文档 (*.docx)", "docx"));
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        pickedFile = fc.getSelectedFile();
        pickedLabel.setText("已选择：" + pickedFile.getName());
        if (nameField.getText().trim().isEmpty()) {
            nameField.setText(pickedFile.getName().replaceFirst("(?i)\\.docx$", ""));
        }
        btnImport.setEnabled(true);
    }

    private void doImportFile() {
        if (pickedFile == null) return;
        String name = nameField.getText().trim();
        if (name.isEmpty()) name = pickedFile.getName().replaceFirst("(?i)\\.docx$", "");
        try (FileInputStream in = new FileInputStream(pickedFile)) {
            showResult(name, app.service().importBank(name, in));
        } catch (Exception e) {
            app.toastError("读取文件失败：" + e.getMessage());
        }
    }

    private void doImportSample() {
        try (InputStream in = getClass().getResourceAsStream("/sample-bank.docx")) {
            if (in == null) {
                app.toastError("未找到内置示例题库");
                return;
            }
            showResult("示例题库", app.service().importBank("示例题库", in));
        } catch (Exception e) {
            app.toastError("导入示例失败：" + e.getMessage());
        }
    }

    private void showResult(String name, Result<ImportResult> res) {
        resultCard.setVisible(true);
        if (res.success && res.data != null) {
            lastBankId = res.data.bankId();
            lastBankName = name;
            String msg = "导入成功：" + res.data.questionCount() + " 题"
                    + (res.data.failedCount() > 0 ? "，跳过 " + res.data.failedCount() + " 题" : "");
            resultTitle.setText(msg);
            resultTitle.setForeground(Theme.CORRECT);
            btnOpen.setVisible(true);
            app.toast(msg);
        } else {
            resultTitle.setText("导入失败：" + res.message);
            resultTitle.setForeground(Theme.WRONG);
            btnOpen.setVisible(false);
            app.toastError("导入失败：" + res.message);
        }
        StringBuilder dbg = new StringBuilder();
        dbg.append("题库名: ").append(name).append('\n');
        dbg.append("状态: ").append(res.success ? "成功" : "失败").append(" (code=").append(res.code).append(")\n");
        if (res.message != null && !res.message.isEmpty()) {
            dbg.append("消息: ").append(res.message).append('\n');
        }
        StringBuilder sb = new StringBuilder();
        if (res.data != null) {
            dbg.append("成功题数: ").append(res.data.questionCount()).append('\n');
            dbg.append("失败/跳过题数: ").append(res.data.failedCount()).append('\n');
            if (res.data.errors() != null && !res.data.errors().isEmpty()) {
                dbg.append("\n--- 错误明细（共 ").append(res.data.errors().size()).append(" 条）---\n");
                for (int i = 0; i < res.data.errors().size(); i++) {
                    ParsedBank.Error err = res.data.errors().get(i);
                    dbg.append(i + 1).append(". [段落 ").append(err.paragraphIndex());
                    if (err.questionNo() > 0) dbg.append(" / 题号 ").append(err.questionNo());
                    dbg.append("] ").append(err.reason()).append('\n');
                    if (i < 8) {
                        sb.append("• ").append(err).append('\n');
                    }
                }
                if (res.data.errors().size() > 8) {
                    sb.append("…另有 ").append(res.data.errors().size() - 8).append(" 条，请点击「错误详情 / Debug」查看全部\n");
                }
            }
        }
        lastDebugText = dbg.toString();
        btnDebug.setVisible(!lastDebugText.isEmpty());
        resultErrors.setText(sb.toString());
        resultErrors.setVisible(sb.length() > 0);
        revalidate();
        repaint();
    }

    private void showDebugDialog() {
        JDialog dlg = new JDialog(SwingUtilities.getWindowAncestor(this), "导入错误详情 / Debug");
        dlg.setSize(680, 480);
        dlg.setLocationRelativeTo(this);
        dlg.setLayout(new BorderLayout());

        JTextArea area = new JTextArea(lastDebugText);
        area.setEditable(false);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        area.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
        dlg.add(new JScrollPane(area), BorderLayout.CENTER);

        JPanel bot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        JButton copy = new JButton("复制全部");
        copy.addActionListener(e -> {
            Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(new StringSelection(lastDebugText), null);
            app.toast("已复制 Debug 信息到剪贴板");
        });
        JButton close = new JButton("关闭");
        close.addActionListener(e -> dlg.dispose());
        bot.add(copy);
        bot.add(close);
        dlg.add(bot, BorderLayout.SOUTH);
        dlg.setVisible(true);
    }
}
