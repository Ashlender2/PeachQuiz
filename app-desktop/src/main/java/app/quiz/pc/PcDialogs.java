package app.quiz.pc;

import app.quiz.core.service.Dto.WrongQuestionView;
import app.quiz.core.sync.ProgressSyncCodec;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.filechooser.FileNameExtensionFilter;

/**
 * Shared dialogs and file import/export flows for the PC desktop app.
 */
final class PcDialogs {
    private PcDialogs() {}

    static void copyToClipboard(String text) {
        Toolkit.getDefaultToolkit().getSystemClipboard()
                .setContents(new StringSelection(text), null);
    }

    static void showTextDialog(Component owner, QuizPcApp app, String title, String content,
                               int width, int height, String copyToast, JButton... extraButtons) {
        JDialog dlg = new JDialog(SwingUtilities.getWindowAncestor(owner), title);
        dlg.setSize(width, height);
        dlg.setLocationRelativeTo(owner);
        dlg.setLayout(new BorderLayout());

        JTextArea area = new JTextArea(content);
        area.setEditable(false);
        area.setLineWrap(true);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        area.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
        dlg.add(new JScrollPane(area), BorderLayout.CENTER);

        JPanel bot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        if (extraButtons != null) {
            for (JButton b : extraButtons) bot.add(b);
        }
        JButton copy = HomePanel.primaryButton("复制全部");
        copy.addActionListener(e -> {
            copyToClipboard(content);
            app.toast(copyToast);
        });
        JButton close = new JButton("关闭");
        close.addActionListener(e -> dlg.dispose());
        bot.add(copy);
        bot.add(close);
        dlg.add(bot, BorderLayout.SOUTH);
        dlg.setVisible(true);
    }

    static void showSyncDialog(Component owner, QuizPcApp app, long bankId, String bankName, Runnable onSynced) {
        String[] opts = {
                "导出PQ2同步码（推荐，体积较小）",
                "导出PQ1同步码（体积较大，兼容性较好，可模糊匹配）",
                "粘贴同步码同步进度",
                "从 .pqsync 文件导入进度",
                "导出完整题库（.pqbank，含当前进度）",
                "导出纯净题库（.pqbank，不含进度）"
        };
        Object chosen = JOptionPane.showInputDialog(owner, "请选择同步或导出操作：", "同步与导出",
                JOptionPane.PLAIN_MESSAGE, null, opts, opts[0]);
        if (chosen == null) return;
        String s = chosen.toString();
        if (s.equals(opts[0])) {
            exportSyncCode(owner, app, bankId, bankName, false);
        } else if (s.equals(opts[1])) {
            exportSyncCode(owner, app, bankId, bankName, true);
        } else if (s.equals(opts[2])) {
            JTextArea area = new JTextArea(6, 44);
            area.setLineWrap(true);
            area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
            int ok = JOptionPane.showConfirmDialog(owner, new JScrollPane(area),
                    "粘贴 PQ2:... 或 PQ1:... 同步码以同步进度",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (ok == JOptionPane.OK_OPTION) {
                applySyncCode(app, bankId, area.getText(), onSynced);
            }
        } else if (s.equals(opts[3])) {
            importSyncFile(owner, app, bankId, onSynced);
        } else if (s.equals(opts[4])) {
            exportBankPackage(owner, app, bankId, bankName, true);
        } else if (s.equals(opts[5])) {
            exportBankPackage(owner, app, bankId, bankName, false);
        }
    }

    private static void exportSyncCode(Component owner, QuizPcApp app, long bankId, String bankName, boolean compatV1) {
        var res = app.service().exportProgressCode(bankId, compatV1);
        if (!res.success || res.data == null) {
            app.toastError("导出失败：" + res.message);
            return;
        }
        String code = res.data;
        String label = compatV1 ? "PQ1 同步码" : "PQ2 同步码";
        if (code.length() > ProgressSyncCodec.CLIPBOARD_WARN_CHARS) {
            Object[] choices = {"导出 .pqsync 文件（推荐）", "仍要复制到剪贴板", "取消"};
            int pick = JOptionPane.showOptionDialog(owner,
                    label + "较长（约 " + (code.length() / 1024) + " KB，" + code.length()
                            + " 字符），直接走剪贴板或聊天发送容易截断/卡顿，建议导出为 .pqsync 文件。",
                    label + "超长提示",
                    JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, choices, choices[0]);
            if (pick == 0) {
                saveSyncFile(owner, app, bankName, code);
            } else if (pick == 1) {
                copyToClipboard(code);
                app.toast("已复制同步码到剪贴板");
            }
            return;
        }
        JButton save = new JButton("存为 .pqsync 文件");
        save.addActionListener(e -> saveSyncFile(owner, app, bankName, code));
        showTextDialog(owner, app,
                label + "（" + code.length() + " 字符 · SHA256 校验）",
                code, 620, 340, "已复制同步码到剪贴板", save);
    }

    private static void saveSyncFile(Component owner, QuizPcApp app, String bankName, String code) {
        File f = pickSaveFile(owner, bankName + ".pqsync", "进度同步文件 (*.pqsync)", "pqsync");
        if (f == null) return;
        try {
            Files.writeString(f.toPath(), code, StandardCharsets.UTF_8);
            app.toast("已导出同步文件：" + f.getName());
        } catch (Exception e) {
            app.toastError("保存 .pqsync 失败：" + e.getMessage());
        }
    }

    private static void importSyncFile(Component owner, QuizPcApp app, long bankId, Runnable onSynced) {
        JFileChooser fc = new JFileChooser();
        fc.setFileFilter(new FileNameExtensionFilter("进度同步文件 (*.pqsync)", "pqsync"));
        if (fc.showOpenDialog(owner) != JFileChooser.APPROVE_OPTION) return;
        try {
            String code = Files.readString(fc.getSelectedFile().toPath(), StandardCharsets.UTF_8);
            applySyncCode(app, bankId, code, onSynced);
        } catch (Exception e) {
            app.toastError("读取 .pqsync 失败：" + e.getMessage());
        }
    }

    private static void applySyncCode(QuizPcApp app, long bankId, String code, Runnable onSynced) {
        var sr = app.service().importProgressCode(bankId, code);
        if (sr.success && sr.data != null) {
            app.toast("同步完成：更新 " + sr.data.updatedCount() + " 题，错题 " + sr.data.wrongSyncedCount() + " 题"
                    + (sr.data.unmatchedCount() > 0 ? "，未匹配 " + sr.data.unmatchedCount() : ""));
            if (onSynced != null) onSynced.run();
        } else {
            app.toastError("同步失败：" + sr.message);
        }
    }

    private static void exportBankPackage(Component owner, QuizPcApp app, long bankId, String bankName, boolean includeProgress) {
        String defaultName = bankName + (includeProgress ? ".pqbank" : "-纯净.pqbank");
        File f = pickSaveFile(owner, defaultName, "PeachQuiz 题库包 (*.pqbank)", "pqbank");
        if (f == null) return;
        try (FileOutputStream out = new FileOutputStream(f)) {
            var r = app.service().exportBankPackage(bankId, includeProgress, out);
            if (r.success) app.toast("已导出题库包（" + r.data + " 题）：" + f.getName());
            else app.toastError("导出题库包失败：" + r.message);
        } catch (Exception e) {
            app.toastError("导出题库包失败：" + e.getMessage());
        }
    }

    static void exportWrongDocx(Component owner, QuizPcApp app, long bankId, String bankName, List<WrongQuestionView> scope) {
        File f = pickSaveFile(owner, bankName + "-错题.docx", "Word 文档 (*.docx)", "docx");
        if (f == null) return;
        try (FileOutputStream out = new FileOutputStream(f)) {
            List<Long> ids = new ArrayList<>();
            for (WrongQuestionView v : scope) ids.add(v.question().id);
            var r = app.service().exportWrongQuestionsByIds(bankId, ids, out);
            if (r.success) app.toast("已导出 " + r.data + " 道错题至 " + f.getName());
            else app.toastError("导出失败：" + r.message);
        } catch (Exception e) {
            app.toastError("导出失败：" + e.getMessage());
        }
    }

    private static File pickSaveFile(Component owner, String defaultName, String desc, String ext) {
        JFileChooser fc = new JFileChooser();
        fc.setSelectedFile(new File(defaultName));
        fc.setFileFilter(new FileNameExtensionFilter(desc, ext));
        if (fc.showSaveDialog(owner) != JFileChooser.APPROVE_OPTION) return null;
        File f = fc.getSelectedFile();
        String suffix = "." + ext.toLowerCase();
        if (!f.getName().toLowerCase().endsWith(suffix)) {
            f = new File(f.getParentFile(), f.getName() + suffix);
        }
        return f;
    }
}
