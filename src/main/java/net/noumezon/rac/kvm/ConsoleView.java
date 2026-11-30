package net.noumezon.rac.kvm;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import javax.swing.JComponent;
import javax.swing.JViewport;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;

/**
 * Draws a console engine's remote screen, scaled, and makes the local mouse
 * the engine's pointer. Keys reach the engine through {@link KvmKeyboard}
 * while this view has the focus.
 */
final class ConsoleView extends JComponent implements Scrollable, RemoteScreen.Listener {
    /** The zoom that fits the picture to the view. */
    static final double FIT = 0;
    private static final Dimension BEFORE_FIRST_FRAME = new Dimension(1024, 768);

    private final ConsoleEngine engine;
    private final RemoteScreen screen;
    private double zoom = FIT;
    private boolean smooth;
    private String message = "";
    private double deviceScale = 1;
    private ScreenMapping mapping;
    private int mappedWidth = -1;
    private int mappedHeight = -1;

    ConsoleView(ConsoleEngine engine) {
        this.engine = engine;
        this.screen = engine.screen();
        setOpaque(true);
        setBackground(Color.BLACK);
        setFocusable(true);
        setFocusTraversalKeysEnabled(false);
        Pointer pointer = new Pointer();
        addMouseListener(pointer);
        addMouseMotionListener(pointer);
        addMouseWheelListener(pointer);
        screen.addListener(this);
    }

    double zoom() {
        return zoom;
    }

    /** View units per remote pixel, or {@link #FIT}. */
    void setZoom(double zoom) {
        this.zoom = zoom > 0 ? zoom : FIT;
        mapping = null;
        revalidate();
        repaint();
    }

    boolean isSmooth() {
        return smooth;
    }

    /** Smooth scaling blurs a little; sharp scaling repeats pixels. */
    void setSmooth(boolean smooth) {
        this.smooth = smooth;
        repaint();
    }

    /** Words shown over the picture, such as "No signal"; "" for none. */
    void setMessage(String message) {
        String text = message == null ? "" : message;
        if (!text.equals(this.message)) {
            this.message = text;
            repaint();
        }
    }

    /** The picture's size at the current zoom; the remote screen's own size when fitting. */
    @Override
    public Dimension getPreferredSize() {
        int w = screen.width();
        int h = screen.height();
        if (w <= 0 || h <= 0) {
            return new Dimension(BEFORE_FIRST_FRAME);
        }
        if (zoom <= 0) {
            return new Dimension(w, h);
        }
        return new Dimension((int) Math.ceil(w * zoom), (int) Math.ceil(h * zoom));
    }

    @Override
    public void screenResized(int width, int height) {
        mapping = null;
        revalidate();
        repaint();
    }

    @Override
    public void screenChanged(int x, int y, int width, int height) {
        ScreenMapping current = mapping();
        if (current != null) {
            repaint(current.toView(x, y, width, height));
        }
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            double device = Math.abs(g2.getTransform().getScaleX());
            if (device > 0 && device != deviceScale) {
                deviceScale = device;
                mapping = null;
            }
            Rectangle clip = g2.getClipBounds();
            g2.setColor(getBackground());
            if (clip != null) {
                g2.fill(clip);
            } else {
                g2.fillRect(0, 0, getWidth(), getHeight());
            }
            ScreenMapping current = mapping();
            if (current != null) {
                g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, smooth
                        ? RenderingHints.VALUE_INTERPOLATION_BILINEAR
                        : RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
                screen.draw(g2, current.x, current.y, current.width, current.height);
            }
            if (!message.isEmpty()) {
                paintMessage(g2);
            }
        } finally {
            g2.dispose();
        }
    }

    private void paintMessage(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(getFont() != null ? getFont().deriveFont(Font.BOLD, 18f) : new Font(Font.SANS_SERIF, Font.BOLD, 18));
        FontMetrics metrics = g.getFontMetrics();
        Rectangle visible = getVisibleRect();
        int textWidth = metrics.stringWidth(message);
        int boxWidth = textWidth + 40;
        int boxHeight = metrics.getHeight() + 24;
        int x = visible.x + (visible.width - boxWidth) / 2;
        int y = visible.y + (visible.height - boxHeight) / 2;
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.75f));
        g.setColor(new Color(0x202020));
        g.fillRoundRect(x, y, boxWidth, boxHeight, 14, 14);
        g.setComposite(AlphaComposite.SrcOver);
        g.setColor(Color.WHITE);
        g.drawString(message, x + 20, y + 12 + metrics.getAscent());
    }

    /** Null before the first frame. */
    private ScreenMapping mapping() {
        int w = screen.width();
        int h = screen.height();
        if (w <= 0 || h <= 0) {
            return null;
        }
        if (mapping == null || mapping.remoteWidth != w || mapping.remoteHeight != h
                || mappedWidth != getWidth() || mappedHeight != getHeight()) {
            mappedWidth = getWidth();
            mappedHeight = getHeight();
            mapping = ScreenMapping.place(mappedWidth, mappedHeight, w, h, zoom, deviceScale);
        }
        return mapping;
    }

    @Override
    public Dimension getPreferredScrollableViewportSize() {
        return getPreferredSize();
    }

    @Override
    public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
        return 16;
    }

    @Override
    public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
        return Math.max((orientation == SwingConstants.HORIZONTAL ? visible.width : visible.height) - 32, 16);
    }

    /** Fitting follows the window; a fixed zoom scrolls once the picture is larger than the window. */
    @Override
    public boolean getScrollableTracksViewportWidth() {
        Container parent = getParent();
        return zoom <= 0 || parent instanceof JViewport && parent.getWidth() > getPreferredSize().width;
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
        Container parent = getParent();
        return zoom <= 0 || parent instanceof JViewport && parent.getHeight() > getPreferredSize().height;
    }

    /** Local mouse to remote pointer, in remote pixels. */
    private final class Pointer extends MouseAdapter {
        /** Sums of trackpad fractions are this close to whole notches. */
        private static final double ROUNDING = 1e-9;
        private double wheel;

        @Override
        public void mousePressed(MouseEvent e) {
            requestFocusInWindow();
            ScreenMapping m = mapping();
            int button = button(e);
            if (m != null && button > 0) {
                engine.pressButton(m.remoteX(e.getX()), m.remoteY(e.getY()), button, e.getClickCount());
            }
        }

        @Override
        public void mouseReleased(MouseEvent e) {
            ScreenMapping m = mapping();
            int button = button(e);
            if (m != null && button > 0) {
                engine.releaseButton(m.remoteX(e.getX()), m.remoteY(e.getY()), button, e.getClickCount());
            }
        }

        @Override
        public void mouseMoved(MouseEvent e) {
            ScreenMapping m = mapping();
            if (m != null) {
                engine.movePointer(m.remoteX(e.getX()), m.remoteY(e.getY()));
            }
        }

        @Override
        public void mouseDragged(MouseEvent e) {
            mouseMoved(e);
        }

        @Override
        public void mouseEntered(MouseEvent e) {
            ScreenMapping m = mapping();
            if (m != null) {
                engine.pointerEntered(m.remoteX(e.getX()), m.remoteY(e.getY()));
            }
        }

        @Override
        public void mouseExited(MouseEvent e) {
            ScreenMapping m = mapping();
            if (m != null) {
                engine.pointerExited(m.remoteX(e.getX()), m.remoteY(e.getY()));
            }
        }

        /** Trackpads send fractions of a notch; the remote gets whole ones. */
        @Override
        public void mouseWheelMoved(MouseWheelEvent e) {
            ScreenMapping m = mapping();
            if (m == null) {
                return;
            }
            wheel += e.getPreciseWheelRotation();
            int notches = (int) (wheel + Math.signum(wheel) * ROUNDING);
            wheel -= notches;
            if (Math.abs(wheel) < ROUNDING) {
                wheel = 0;
            }
            if (notches != 0) {
                engine.turnWheel(m.remoteX(e.getX()), m.remoteY(e.getY()), notches);
            }
        }

        private int button(MouseEvent e) {
            switch (e.getButton()) {
                case MouseEvent.BUTTON1:
                    return 1;
                case MouseEvent.BUTTON2:
                    return 2;
                case MouseEvent.BUTTON3:
                    return 3;
                default:
                    return 0;
            }
        }
    }
}
