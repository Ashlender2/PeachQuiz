package app.quiz.pc;

import app.quiz.core.model.AnswerMode;
import app.quiz.core.service.QuizService;
import app.quiz.desktop.DesktopQuiz;

import com.formdev.flatlaf.FlatLightLaf;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.prefs.Preferences;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

public class QuizPcApp extends JFrame {
    private static final String PREF_MODE = "default_mode";
    private final Preferences prefs = Preferences.userNodeForPackage(QuizPcApp.class);
    private final KeyBindings keyBindings = new KeyBindings(prefs);
    private final QuizService service;

    private final CardLayout cards = new CardLayout();
    private final JPanel content = new JPanel(cards);
    private final HomePanel homePanel;
    private final ImportPanel importPanel;
    private final ProfilePanel profilePanel;

    private final JButton navHome, navImport, navProfile;
    private final JLabel toastLabel = new JLabel(" ");

    public QuizPcApp(QuizService service) {
        super("静心刷题 · 离线桌面版");
        this.service = service;

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(960, 660));
        setSize(1120, 740);
        setLocationRelativeTo(null);

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Theme.BG);

        // Sidebar
        JPanel sidebar = new JPanel();
        sidebar.setLayout(new BoxLayout(sidebar, BoxLayout.Y_AXIS));
        sidebar.setBackground(Theme.SIDEBAR);
        sidebar.setPreferredSize(new Dimension(210, 0));
        sidebar.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, Theme.STROKE));

        JPanel brand = new JPanel(new GridLayout(2, 1, 0, 2));
        brand.setOpaque(false);
        brand.setBorder(BorderFactory.createEmptyBorder(22, 20, 22, 16));
        brand.setMaximumSize(new Dimension(Integer.MAX_VALUE, 90));
        JLabel title = new JLabel("静心刷题");
        title.setFont(Theme.font(Font.BOLD, 20));
        title.setForeground(Theme.PRIMARY);
        JLabel sub = new JLabel("纯离线 · 本地 SQLite");
        sub.setFont(Theme.font(Font.PLAIN, 12));
        sub.setForeground(Theme.TEXT_MUTED);
        brand.add(title);
        brand.add(sub);
        sidebar.add(brand);

        navHome = navButton("题库主页");
        navImport = navButton("导入题库");
        navProfile = navButton("个人中心");
        sidebar.add(wrapNav(navHome));
        sidebar.add(Box.createVerticalStrut(6));
        sidebar.add(wrapNav(navImport));
        sidebar.add(Box.createVerticalStrut(6));
        sidebar.add(wrapNav(navProfile));
        sidebar.add(Box.createVerticalGlue());

        JLabel footer = new JLabel("v1.0.0  无网络访问");
        footer.setFont(Theme.font(Font.PLAIN, 11));
        footer.setForeground(Theme.TEXT_MUTED);
        footer.setBorder(BorderFactory.createEmptyBorder(14, 20, 18, 14));
        sidebar.add(footer);

        // Main area
        homePanel = new HomePanel(this);
        importPanel = new ImportPanel(this);
        profilePanel = new ProfilePanel(this);
        content.setBackground(Theme.BG);
        content.add(homePanel, "home");
        content.add(importPanel, "import");
        content.add(profilePanel, "profile");

        // Status toast strip (non-intrusive replacement for popups)
        JPanel statusBar = new JPanel(new BorderLayout());
        statusBar.setBackground(Theme.SURFACE);
        statusBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.STROKE),
                BorderFactory.createEmptyBorder(6, 18, 6, 18)));
        toastLabel.setFont(Theme.font(Font.PLAIN, 12));
        toastLabel.setForeground(Theme.TEXT_SUB);
        statusBar.add(toastLabel, BorderLayout.WEST);

        JPanel right = new JPanel(new BorderLayout());
        right.add(content, BorderLayout.CENTER);
        right.add(statusBar, BorderLayout.SOUTH);

        root.add(sidebar, BorderLayout.WEST);
        root.add(right, BorderLayout.CENTER);
        setContentPane(root);

        navHome.addActionListener(e -> showTab("home"));
        navImport.addActionListener(e -> showTab("import"));
        navProfile.addActionListener(e -> showTab("profile"));

        showTab("home");
    }

    private JButton navButton(String text) {
        JButton b = new JButton(text);
        b.setFont(Theme.font(Font.PLAIN, 14));
        b.setFocusPainted(false);
        b.setBorderPainted(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setHorizontalAlignment(JButton.LEFT);
        b.setBorder(BorderFactory.createEmptyBorder(10, 16, 10, 16));
        b.putClientProperty("JButton.buttonType", "roundRect");
        return b;
    }

    private JPanel wrapNav(JButton b) {
        JPanel p = new JPanel(new BorderLayout());
        p.setOpaque(false);
        p.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        p.add(b, BorderLayout.CENTER);
        return p;
    }

    public void showTab(String tab) {
        styleNav(navHome, "home".equals(tab));
        styleNav(navImport, "import".equals(tab));
        styleNav(navProfile, "profile".equals(tab));
        cards.show(content, tab);
        if ("home".equals(tab)) homePanel.showBanks();
        if ("profile".equals(tab)) profilePanel.refresh();
    }

    private void styleNav(JButton b, boolean active) {
        b.setBackground(active ? Theme.PRIMARY_BG : Theme.SIDEBAR);
        b.setForeground(active ? Theme.PRIMARY : Theme.TEXT);
        b.setFont(Theme.font(active ? Font.BOLD : Font.PLAIN, 14));
    }

    public void openBank(long bankId, String bankName) {
        showTab("home");
        homePanel.showBank(bankId, bankName);
    }

    public void openWrongBook(long bankId, String bankName) {
        showTab("home");
        homePanel.showWrongBook(bankId, bankName);
    }

    public void toast(String message) {
        toastLabel.setText(message);
        toastLabel.setForeground(Theme.TEXT_SUB);
    }

    public void toastError(String message) {
        toastLabel.setText(message);
        toastLabel.setForeground(Theme.WRONG);
    }

    public KeyBindings keyBindings() {
        return keyBindings;
    }

    public void refreshKeyBindings() {
        homePanel.installKeyBindings();
    }

    public QuizService service() {
        return service;
    }

    public AnswerMode defaultMode() {
        try {
            return AnswerMode.valueOf(prefs.get(PREF_MODE, AnswerMode.PRACTICE.name()));
        } catch (IllegalArgumentException e) {
            return AnswerMode.PRACTICE;
        }
    }

    public void setDefaultMode(AnswerMode mode) {
        prefs.put(PREF_MODE, mode.name());
        toast("默认模式已设为：" + (mode == AnswerMode.QUICK ? "快刷模式" : "练习模式"));
    }

    public static void main(String[] args) {
        FlatLightLaf.setup();
        UIManager.put("defaultFont", Theme.font(Font.PLAIN, 13));
        UIManager.put("Button.arc", 10);
        UIManager.put("Component.arc", 10);
        UIManager.put("TextComponent.arc", 10);
        UIManager.put("Component.accentColor", Theme.PRIMARY);

        SwingUtilities.invokeLater(() -> {
            try {
                Path dir = Path.of(System.getProperty("user.home"), ".quiz-app");
                Files.createDirectories(dir);
                QuizService service = DesktopQuiz.open(dir.resolve("quiz.db"));
                new QuizPcApp(service).setVisible(true);
            } catch (Exception e) {
                throw new RuntimeException("启动失败: " + e.getMessage(), e);
            }
        });
    }
}
