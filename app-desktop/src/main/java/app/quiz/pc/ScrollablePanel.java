package app.quiz.pc;

import java.awt.Dimension;
import java.awt.Rectangle;
import javax.swing.JPanel;
import javax.swing.Scrollable;
import javax.swing.SwingUtilities;

/**
 * JPanel that always tracks the JScrollPane viewport's width so wrapped text and cards fit the
 * window automatically on initial display without manual window resizing.
 */
public class ScrollablePanel extends JPanel implements Scrollable {
    private int lastWidth = -1;

    @Override
    public Dimension getPreferredScrollableViewportSize() {
        return getPreferredSize();
    }

    @Override
    public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
        return 20;
    }

    @Override
    public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
        return Math.max(60, visibleRect.height - 40);
    }

    @Override
    public boolean getScrollableTracksViewportWidth() {
        return true;
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
        return false;
    }

    @Override
    public void setBounds(int x, int y, int width, int height) {
        boolean widthChanged = width > 0 && width != lastWidth;
        lastWidth = width;
        super.setBounds(x, y, width, height);
        if (widthChanged) {
            SwingUtilities.invokeLater(() -> {
                revalidate();
                repaint();
            });
        }
    }
}
