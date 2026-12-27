package app.quiz.pc;

import java.awt.Color;
import java.awt.Font;
import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.border.Border;

public final class Theme {
    private Theme() {}

    public static final Color PRIMARY = new Color(0x3B, 0x5B, 0xDB);
    public static final Color PRIMARY_BG = new Color(0xE7, 0xEC, 0xFF);
    public static final Color BG = new Color(0xF5, 0xF7, 0xFB);
    public static final Color SIDEBAR = new Color(0xFF, 0xFF, 0xFF);
    public static final Color SURFACE = Color.WHITE;
    public static final Color STROKE = new Color(0xE4, 0xE8, 0xF0);
    public static final Color TEXT = new Color(0x1D, 0x24, 0x33);
    public static final Color TEXT_SUB = new Color(0x66, 0x70, 0x85);
    public static final Color TEXT_MUTED = new Color(0x98, 0xA2, 0xB3);

    public static final Color CORRECT = new Color(0x12, 0xB7, 0x6A);
    public static final Color CORRECT_BG = new Color(0xEC, 0xFD, 0xF3);
    public static final Color CORRECT_STROKE = new Color(0x6C, 0xE9, 0xA6);

    public static final Color WRONG = new Color(0xF0, 0x44, 0x38);
    public static final Color WRONG_BG = new Color(0xFE, 0xF3, 0xF2);
    public static final Color WRONG_STROKE = new Color(0xFD, 0xA2, 0x9B);

    public static Font font(int style, int size) {
        return new Font("Microsoft YaHei UI", style, size);
    }

    public static Border cardBorder() {
        return BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(STROKE, 1, true),
                BorderFactory.createEmptyBorder(16, 18, 16, 18));
    }

    public static JPanel card() {
        JPanel p = new JPanel() {
            @Override
            public java.awt.Dimension getMaximumSize() {
                java.awt.Dimension pref = getPreferredSize();
                return new java.awt.Dimension(Integer.MAX_VALUE, pref.height);
            }
        };
        p.setBackground(SURFACE);
        p.setBorder(cardBorder());
        return p;
    }
}
