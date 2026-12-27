package app.quiz.pc;

import java.awt.Dimension;
import java.awt.Font;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;

/**
 * Read-only multi-line wrapping text component that reports its exact wrapped height inside
 * BoxLayout / BorderLayout containers as soon as a real width is assigned.
 */
public class WrapTextArea extends JTextArea {
    private int lastWidth = -1;

    public WrapTextArea() {
        this("");
    }

    public WrapTextArea(String text) {
        super(text);
        setEditable(false);
        setLineWrap(true);
        setWrapStyleWord(true);
        setOpaque(false);
        setBorder(null);
        setFocusable(false);
    }

    public WrapTextArea(String text, Font font, java.awt.Color fg) {
        this(text);
        setFont(font);
        setForeground(fg);
    }

    @Override
    public Dimension getMaximumSize() {
        Dimension pref = getPreferredSize();
        return new Dimension(Integer.MAX_VALUE, pref.height);
    }

    @Override
    public void setBounds(int x, int y, int width, int height) {
        boolean widthChanged = width > 0 && width != lastWidth;
        lastWidth = width;
        super.setBounds(x, y, width, height);
        if (widthChanged) {
            Dimension pref = getPreferredSize();
            if (pref.height != height) {
                SwingUtilities.invokeLater(() -> {
                    revalidate();
                    if (getParent() != null) {
                        getParent().revalidate();
                    }
                });
            }
        }
    }
}
