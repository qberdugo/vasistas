package net.noumezon.rac.kvm;

import java.awt.AWTEvent;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FileDialog;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.awt.KeyboardFocusManager;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.event.AWTEventListener;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;
import javax.imageio.ImageIO;
import javax.swing.AbstractAction;
import javax.swing.AbstractButton;
import javax.swing.Action;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JLayeredPane;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JRadioButtonMenuItem;
import javax.swing.JScrollPane;
import javax.swing.JToggleButton;
import javax.swing.JToolBar;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.WindowConstants;
import javax.swing.event.MenuEvent;
import javax.swing.event.MenuListener;

/**
 * The modern console's window: a console engine's remote screen with this
 * app's toolbar, menus and status bar. It remembers its bounds, zoom and
 * scaling. In full screen the toolbar shows while the pointer rests at the
 * top edge. Closing the window ends the session.
 */
final class ConsoleWindow implements ConsoleEngine.Host, RemoteScreen.Listener, NativeWindowing.FullScreenListener {
    private static final String PREFERENCES = "net/noumezon/rac/console";
    private static final String ZOOM = "zoom";
    private static final String SMOOTH = "smooth";
    private static final String TOOLBAR = "toolbar";
    private static final String BOUNDS = "bounds";
    /** Fit, Actual Size and Double Size, in the order of their actions. */
    private static final double[] ZOOMS = {ConsoleView.FIT, 1, 2};
    /** How long the pointer rests at the top edge before the full-screen toolbar shows, and how long it stays after. */
    private static final int REVEAL_MILLIS = 250;
    private static final int CONCEAL_MILLIS = 1200;
    private static final int NOTICE_MILLIS = 4000;
    /** How often the status bar asks what the virtual media window serves, and again after no answer. */
    private static final long MEDIA_POLL_MILLIS = 500;
    private static final long MEDIA_RETRY_MILLIS = 5000;
    /** The macOS menu bar's height, when the screen does not say. */
    private static final int MAC_MENU_BAR = 24;

    /** What the window's menu items and toolbar buttons do. */
    private enum Command {
        REFRESH, SAVE_SCREENSHOT, COPY_SCREENSHOT, CLOSE, PASTE, COPY_TEXT,
        FIT, ACTUAL_SIZE, DOUBLE_SIZE, SMOOTH, TOOLBAR, FULL_SCREEN
    }

    private final ConsoleEngine engine;
    private final RemoteScreen screen;
    private final String cardName;
    private final Preferences preferences;
    /** Null without a launcher that offers the Server menu. */
    private final ServerControl server;
    private final JMenuItem serverState = new JMenuItem("Asking the card about the server\u2026");
    private final Map<ServerControl.Power, JMenuItem> powerItems =
            new EnumMap<ServerControl.Power, JMenuItem>(ServerControl.Power.class);
    private final JMenuItem openMedia = new JMenuItem("Open Virtual Media\u2026");
    /** Null without a launcher. */
    private final MediaIndicator mediaIndicator;
    private final Settings settings = new Settings();
    private final JFrame frame;
    private final ConsoleView view;
    private final KvmKeyboard keyboard;
    private final Action refresh;
    private final Action saveScreenshot;
    private final Action copyScreenshot;
    private final Action close;
    private final Action paste;
    private final Action copyText;
    private final Action[] zooms;
    private final Action smooth;
    private final Action showToolbar;
    private final Action fullScreenSwitch;
    private final JToolBar toolbar;
    private final JPanel statusBar;
    private final JPanel overlay = new JPanel(new BorderLayout());
    private final JLabel state = new JLabel(" ");
    private final JLabel notice = new JLabel(" ");
    private final JLabel security = new JLabel(" ");
    private final JLabel resolution = new JLabel(" ");
    private final JLabel rate = new JLabel(" ");
    private final Timer reveal;
    private final Timer conceal;
    private final Timer clearNotice;
    private final Runnable nativeFullScreen;
    private ConsoleStatus status = ConsoleStatus.CONNECTING;
    private boolean shown;
    private boolean fullScreen;
    private volatile boolean closing;
    private int menuBarHeight = MAC_MENU_BAR;
    private long lastUpdates;

    ConsoleWindow(ConsoleEngine engine, String cardName) {
        this(engine, cardName, Preferences.userRoot().node(PREFERENCES), ModernConsole.serverControl());
    }

    ConsoleWindow(ConsoleEngine engine, String cardName, Preferences preferences, ServerControl server) {
        this.engine = engine;
        this.screen = engine.screen();
        this.cardName = cardName;
        this.preferences = preferences;
        this.server = server;
        frame = new JFrame(cardName.isEmpty() ? "Remote console" : cardName + " \u2014 Console");
        frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        frame.setMinimumSize(new Dimension(320, 240));
        view = new ConsoleView(engine);
        view.setZoom(preferences.getDouble(ZOOM, ConsoleView.FIT));
        view.setSmooth(preferences.getBoolean(SMOOTH, false));
        keyboard = new KvmKeyboard(settings, view, engine);
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(keyboard);

        refresh = command(Command.REFRESH, "Refresh Picture", shortcut(KeyEvent.VK_R, 0),
                "Ask the card for the whole picture again");
        saveScreenshot = command(Command.SAVE_SCREENSHOT, "Save Screenshot\u2026", shortcut(KeyEvent.VK_S, 0),
                "Save the remote screen as a PNG file");
        copyScreenshot = command(Command.COPY_SCREENSHOT, "Copy Screenshot", null,
                "Copy the remote screen to the clipboard as a picture");
        close = command(Command.CLOSE, "Close Console", shortcut(KeyEvent.VK_W, 0),
                "End the session, so the card frees the console");
        paste = command(Command.PASTE, "Paste as Typing", null,
                "Type the clipboard's text into the remote machine (" + (Settings.MAC ? "\u2318V" : "Ctrl+Shift+V") + ")");
        copyText = command(Command.COPY_TEXT, "Copy Screen Text\u2026", null,
                "Read the text on the remote screen into the clipboard (" + (Settings.MAC ? "\u2318C" : "Ctrl+Shift+C") + ")");
        zooms = new Action[] {
            toggle(Command.FIT, "Fit to Window", shortcut(KeyEvent.VK_0, 0), "Scale the picture to the window"),
            toggle(Command.ACTUAL_SIZE, "Actual Size", shortcut(KeyEvent.VK_1, 0), "One remote pixel per point"),
            toggle(Command.DOUBLE_SIZE, "Double Size", shortcut(KeyEvent.VK_2, 0), "Two points per remote pixel"),
        };
        selectZoom(view.zoom());
        smooth = toggle(Command.SMOOTH, "Smooth Scaling", null, "Blend pixels when scaling, instead of repeating them");
        smooth.putValue(Action.SELECTED_KEY, view.isSmooth());
        showToolbar = toggle(Command.TOOLBAR, "Show Toolbar", shortcut(KeyEvent.VK_T, InputEvent.ALT_DOWN_MASK), null);
        showToolbar.putValue(Action.SELECTED_KEY, preferences.getBoolean(TOOLBAR, true));
        fullScreenSwitch = toggle(Command.FULL_SCREEN, "Full Screen",
                Settings.MAC ? KeyStroke.getKeyStroke(KeyEvent.VK_F, InputEvent.META_DOWN_MASK | InputEvent.CTRL_DOWN_MASK)
                        : null, "Show the remote screen on the whole screen");

        toolbar = toolbar();
        toolbar.setVisible(selected(showToolbar));
        mediaIndicator = server == null ? null : new MediaIndicator(new Runnable() {
            @Override
            public void run() {
                askForMedia();
            }
        });
        statusBar = statusBar();
        overlay.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Color.GRAY));
        JScrollPane scroller = new JScrollPane(view);
        scroller.setBorder(BorderFactory.createEmptyBorder());
        scroller.getViewport().setBackground(Color.BLACK);
        frame.getContentPane().add(toolbar, BorderLayout.NORTH);
        frame.getContentPane().add(scroller, BorderLayout.CENTER);
        frame.getContentPane().add(statusBar, BorderLayout.SOUTH);
        nativeFullScreen = NativeWindowing.nativeFullScreen(frame, this);
        frame.setJMenuBar(menus());

        reveal = oneShot(REVEAL_MILLIS, new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                showOverlay();
            }
        });
        conceal = oneShot(CONCEAL_MILLIS, new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                overlay.setVisible(false);
            }
        });
        clearNotice = oneShot(NOTICE_MILLIS, new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                notice.setText(" ");
            }
        });
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                close();
            }

            @Override
            public void windowActivated(WindowEvent e) {
                view.requestFocusInWindow();
            }

            @Override
            public void windowDeactivated(WindowEvent e) {
                keyboard.releaseAll();
            }
        });
        frame.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentMoved(ComponentEvent e) {
                saveBounds();
            }

            @Override
            public void componentResized(ComponentEvent e) {
                saveBounds();
            }
        });
        Toolkit.getDefaultToolkit().addAWTEventListener(new AWTEventListener() {
            @Override
            public void eventDispatched(AWTEvent event) {
                pointerMoved((MouseEvent) event);
            }
        }, AWTEvent.MOUSE_MOTION_EVENT_MASK);
        NativeWindowing.onQuit(new Runnable() {
            @Override
            public void run() {
                close();
            }
        });
        screen.addListener(this);
        new Timer(1000, new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                tick();
            }
        }).start();
        engine.attach(this);
        if (server != null) {
            refreshServerState();
            watchMedia();
        }
        System.err.println("vasistas: modern console; typing for a " + settings.layout.name
                + " remote keyboard, changed in its Keyboard menu.");
    }

    @Override
    public void showConsole() {
        if (shown) {
            return;
        }
        shown = true;
        Rectangle saved = parseBounds(preferences.get(BOUNDS, null));
        if (saved != null && onSomeScreen(saved)) {
            frame.setBounds(saved);
        } else {
            frame.pack();
            fitOnScreen();
            frame.setLocationRelativeTo(null);
        }
        frame.setVisible(true);
        int top = Toolkit.getDefaultToolkit().getScreenInsets(frame.getGraphicsConfiguration()).top;
        if (top > 0) {
            menuBarHeight = top;
        }
        view.requestFocusInWindow();
    }

    /**
     * HP asks for full screen instead of showing its window when its last
     * session ended there; this window starts as the user left it instead.
     */
    @Override
    public void requestFullScreen(boolean on) {
        if (!shown) {
            showConsole();
        } else if (!closing) {
            setFullScreen(on);
        }
    }

    @Override
    public void statusChanged(ConsoleStatus next) {
        status = next;
        state.setText(next.describe());
        view.setMessage(next.ended ? "Session ended"
                : next.connected && next.video != ConsoleStatus.Video.RUNNING ? next.describe() : "");
    }

    @Override
    public void screenResized(int width, int height) {
        resolution.setText(width + " \u00D7 " + height);
        if (shown && view.zoom() > 0) {
            packToPicture();
        }
    }

    @Override
    public void screenChanged(int x, int y, int width, int height) {
        // The view repaints itself.
    }

    @Override
    public void fullScreenChanged(boolean on) {
        fullScreenSwitch.putValue(Action.SELECTED_KEY, on);
        if (on == fullScreen) {
            return;
        }
        fullScreen = on;
        statusBar.setVisible(!on);
        if (on) {
            frame.getContentPane().remove(toolbar);
            toolbar.setVisible(true);
            overlay.add(toolbar, BorderLayout.CENTER);
            overlay.setVisible(false);
            frame.getLayeredPane().add(overlay, JLayeredPane.PALETTE_LAYER);
        } else {
            reveal.stop();
            conceal.stop();
            frame.getLayeredPane().remove(overlay);
            overlay.remove(toolbar);
            toolbar.setVisible(selected(showToolbar));
            frame.getContentPane().add(toolbar, BorderLayout.NORTH);
        }
        frame.getContentPane().revalidate();
        frame.getLayeredPane().repaint();
        view.requestFocusInWindow();
    }

    private void perform(Command command, boolean selected) {
        switch (command) {
            case REFRESH:
                engine.refreshScreen();
                break;
            case SAVE_SCREENSHOT:
                saveScreenshot();
                break;
            case COPY_SCREENSHOT:
                copyScreenshot();
                break;
            case CLOSE:
                close();
                break;
            case PASTE:
                keyboard.paste(frame);
                break;
            case COPY_TEXT:
                keyboard.copyScreenText(frame);
                break;
            case FIT:
                setZoom(ConsoleView.FIT);
                break;
            case ACTUAL_SIZE:
                setZoom(1);
                break;
            case DOUBLE_SIZE:
                setZoom(2);
                break;
            case SMOOTH:
                view.setSmooth(selected);
                preferences.putBoolean(SMOOTH, selected);
                break;
            case TOOLBAR:
                preferences.putBoolean(TOOLBAR, selected);
                if (!fullScreen) {
                    toolbar.setVisible(selected);
                    frame.getContentPane().revalidate();
                }
                break;
            case FULL_SCREEN:
                setFullScreen(selected);
                break;
            default:
                break;
        }
        view.requestFocusInWindow();
    }

    private void setZoom(double zoom) {
        selectZoom(zoom);
        view.setZoom(zoom);
        preferences.putDouble(ZOOM, zoom);
        if (zoom > 0) {
            packToPicture();
        }
    }

    private void selectZoom(double zoom) {
        for (int i = 0; i < zooms.length; i++) {
            zooms[i].putValue(Action.SELECTED_KEY, ZOOMS[i] == zoom);
        }
    }

    /** At a fixed zoom, the window takes the picture's size, as far as the screen allows. */
    private void packToPicture() {
        if (shown && !fullScreen && (frame.getExtendedState() & JFrame.MAXIMIZED_BOTH) == 0) {
            frame.pack();
            fitOnScreen();
        }
    }

    private void setFullScreen(boolean on) {
        if (!shown || on == fullScreen) {
            fullScreenSwitch.putValue(Action.SELECTED_KEY, fullScreen);
            return;
        }
        if (nativeFullScreen != null) {
            nativeFullScreen.run();
            return;
        }
        GraphicsDevice device = frame.getGraphicsConfiguration().getDevice();
        device.setFullScreenWindow(on ? frame : null);
        fullScreenChanged(on);
    }

    /** Any pointer motion in this window, in full screen: resting at the top edge shows the toolbar. */
    private void pointerMoved(MouseEvent e) {
        if (!fullScreen || !(e.getSource() instanceof Component)) {
            return;
        }
        Component source = (Component) e.getSource();
        if (source != frame && SwingUtilities.getWindowAncestor(source) != frame) {
            return;
        }
        Point p = SwingUtilities.convertPoint(source, e.getPoint(), frame.getLayeredPane());
        if (overlay.isVisible()) {
            if (p.y < overlay.getY() + overlay.getHeight()) {
                conceal.stop();
            } else if (!conceal.isRunning()) {
                conceal.restart();
            }
        } else if (p.y <= 1) {
            if (!reveal.isRunning()) {
                reveal.restart();
            }
        } else {
            reveal.stop();
        }
    }

    /** Below the macOS menu bar, which shows at the same edge. */
    private void showOverlay() {
        if (!fullScreen) {
            return;
        }
        JLayeredPane layers = frame.getLayeredPane();
        int top = Settings.MAC ? menuBarHeight : 0;
        overlay.setBounds(0, top, layers.getWidth(), overlay.getPreferredSize().height);
        overlay.setVisible(true);
        overlay.revalidate();
        overlay.repaint();
    }

    private void close() {
        if (closing) {
            return;
        }
        saveBounds();
        closing = true;
        try {
            preferences.flush();
        } catch (BackingStoreException e) {
            System.err.println("vasistas: the console's settings were not saved: " + e.getMessage());
        }
        keyboard.releaseAll();
        engine.close();
    }

    private void saveBounds() {
        if (shown && !closing && !fullScreen && (frame.getExtendedState() & JFrame.MAXIMIZED_BOTH) == 0) {
            preferences.put(BOUNDS, formatBounds(frame.getBounds()));
        }
    }

    private void tick() {
        long updates = screen.updates();
        rate.setText(shown ? (updates - lastUpdates) + " fps" : " ");
        lastUpdates = updates;
        String[] encryption = ModernConsole.encryption();
        if (encryption != null) {
            security.setText(encryption[0]);
            security.setToolTipText(encryption[1]);
        } else if (status.connected) {
            security.setText("Not encrypted");
            security.setToolTipText("The viewer made no encrypted connection to the card, so the console's"
                    + " traffic is not encrypted.");
        }
    }

    private void saveScreenshot() {
        BufferedImage shot = screen.snapshot();
        if (shot == null) {
            notice("There is no picture yet.");
            return;
        }
        FileDialog dialog = new FileDialog(frame, "Save Screenshot", FileDialog.SAVE);
        File desktop = new File(System.getProperty("user.home"), "Desktop");
        if (desktop.isDirectory()) {
            dialog.setDirectory(desktop.getPath());
        }
        dialog.setFile(screenshotName(cardName, new Date()));
        dialog.setVisible(true);
        if (dialog.getFile() == null) {
            return;
        }
        String name = dialog.getFile().toLowerCase(Locale.ROOT).endsWith(".png") ? dialog.getFile()
                : dialog.getFile() + ".png";
        File file = new File(dialog.getDirectory(), name);
        try {
            if (!ImageIO.write(shot, "png", file)) {
                throw new IOException("this Java cannot write PNG files");
            }
            notice("Saved " + file.getName() + ".");
        } catch (IOException e) {
            JOptionPane.showMessageDialog(frame, "The screenshot was not saved: " + e.getMessage(), "Save Screenshot",
                    JOptionPane.ERROR_MESSAGE);
        }
    }

    private void copyScreenshot() {
        BufferedImage shot = screen.snapshot();
        if (shot == null) {
            notice("There is no picture yet.");
            return;
        }
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(ScreenshotSelection.forClipboard(shot), null);
        notice("Copied the screenshot.");
    }

    private void notice(String text) {
        notice.setText(text);
        clearNotice.restart();
    }

    /** "Console 192.0.2.10 2026-11-29 at 03.15.22.png", like macOS names its screenshots. */
    static String screenshotName(String cardName, Date when) {
        String card = cardName.replaceAll("[/\\\\:*?\"<>|]", "-").trim();
        return "Console " + (card.isEmpty() ? "" : card + " ")
                + new SimpleDateFormat("yyyy-MM-dd 'at' HH.mm.ss").format(when) + ".png";
    }

    static String formatBounds(Rectangle bounds) {
        return bounds.x + "," + bounds.y + "," + bounds.width + "," + bounds.height;
    }

    /** Null unless "x,y,width,height" with a usable size. */
    static Rectangle parseBounds(String text) {
        if (text == null) {
            return null;
        }
        String[] parts = text.split(",");
        if (parts.length != 4) {
            return null;
        }
        try {
            Rectangle bounds = new Rectangle(Integer.parseInt(parts[0].trim()), Integer.parseInt(parts[1].trim()),
                    Integer.parseInt(parts[2].trim()), Integer.parseInt(parts[3].trim()));
            return bounds.width >= 100 && bounds.height >= 100 ? bounds : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Whether enough of the window would show on a screen connected now to be grabbed. */
    private static boolean onSomeScreen(Rectangle bounds) {
        for (GraphicsDevice device : GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()) {
            Rectangle visible = device.getDefaultConfiguration().getBounds().intersection(bounds);
            if (visible.width >= 100 && visible.height >= 50) {
                return true;
            }
        }
        return false;
    }

    /** Keeps the window within the screen's usable area; the picture then scrolls, or fits. */
    private void fitOnScreen() {
        GraphicsConfiguration config = frame.getGraphicsConfiguration();
        Rectangle usable = config.getBounds();
        Insets insets = Toolkit.getDefaultToolkit().getScreenInsets(config);
        usable = new Rectangle(usable.x + insets.left, usable.y + insets.top,
                usable.width - insets.left - insets.right, usable.height - insets.top - insets.bottom);
        Dimension size = frame.getSize();
        if (size.width > usable.width || size.height > usable.height) {
            frame.setSize(Math.min(size.width, usable.width), Math.min(size.height, usable.height));
        }
        Rectangle bounds = frame.getBounds();
        if (!usable.contains(bounds)) {
            frame.setLocation(Math.max(usable.x, Math.min(bounds.x, usable.x + usable.width - bounds.width)),
                    Math.max(usable.y, Math.min(bounds.y, usable.y + usable.height - bounds.height)));
        }
    }

    private JToolBar toolbar() {
        JToolBar bar = new JToolBar();
        bar.setFloatable(false);
        bar.setFocusable(false);
        JPopupMenu send = new JPopupMenu();
        KvmEnhancer.addSendItems(send, frame, keyboard);
        bar.add(menuButton("Send Keys", "Send keys that this Mac keeps for itself, such as Ctrl+Alt+F1", send));
        bar.add(button(paste, "Paste"));
        bar.add(button(copyText, "Copy Text"));
        JPopupMenu screenshot = new JPopupMenu();
        screenshot.add(new JMenuItem(saveScreenshot));
        screenshot.add(new JMenuItem(copyScreenshot));
        bar.add(menuButton("Screenshot", "Save or copy the remote screen", screenshot));
        bar.addSeparator();
        String[] labels = {"Fit", "100%", "200%"};
        for (int i = 0; i < zooms.length; i++) {
            bar.add(button(zooms[i], labels[i]));
        }
        bar.add(button(smooth, "Smooth"));
        bar.addSeparator();
        bar.add(button(fullScreenSwitch, "Full Screen"));
        bar.add(button(refresh, "Refresh"));
        return bar;
    }

    private JPanel statusBar() {
        JPanel bar = new JPanel();
        bar.setLayout(new BoxLayout(bar, BoxLayout.X_AXIS));
        bar.setBorder(BorderFactory.createEmptyBorder(3, 10, 3, 10));
        bar.add(state);
        bar.add(Box.createHorizontalStrut(16));
        bar.add(notice);
        bar.add(Box.createHorizontalGlue());
        if (mediaIndicator != null) {
            bar.add(mediaIndicator);
            bar.add(Box.createHorizontalStrut(16));
        }
        bar.add(security);
        bar.add(Box.createHorizontalStrut(16));
        bar.add(resolution);
        bar.add(Box.createHorizontalStrut(16));
        bar.add(rate);
        return bar;
    }

    private JMenuBar menus() {
        JMenuBar bar = new JMenuBar();
        JMenu console = new JMenu("Console");
        console.add(new JMenuItem(refresh));
        console.addSeparator();
        console.add(new JMenuItem(saveScreenshot));
        console.add(new JMenuItem(copyScreenshot));
        console.addSeparator();
        console.add(new JMenuItem(close));
        bar.add(console);

        JMenu viewMenu = new JMenu("View");
        for (Action zoom : zooms) {
            viewMenu.add(new JRadioButtonMenuItem(zoom));
        }
        viewMenu.add(new JCheckBoxMenuItem(smooth));
        viewMenu.addSeparator();
        viewMenu.add(new JCheckBoxMenuItem(showToolbar));
        if (nativeFullScreen == null) {
            // macOS adds its own Enter Full Screen item to a View menu, for windows that can go full screen.
            viewMenu.add(new JCheckBoxMenuItem(fullScreenSwitch));
        }
        bar.add(viewMenu);

        bar.add(KvmEnhancer.menu(frame, keyboard, settings, false));
        if (server != null) {
            bar.add(serverMenu());
        }

        List<Action> engineActions = engine.actions();
        if (!engineActions.isEmpty()) {
            JMenu session = new JMenu("Session");
            for (Action action : engineActions) {
                session.add(new JMenuItem(action));
            }
            bar.add(session);
        }
        return bar;
    }

    /** The server's power, which the launcher confirms with the user, and the virtual media window. */
    private JMenu serverMenu() {
        JMenu menu = new JMenu("Server");
        serverState.setEnabled(false);
        menu.add(serverState);
        menu.addSeparator();
        for (final ServerControl.Power power : ServerControl.Power.values()) {
            JMenuItem item = new JMenuItem(power.title + "\u2026");
            item.setEnabled(false);
            item.addActionListener(new ActionListener() {
                @Override
                public void actionPerformed(ActionEvent e) {
                    askForPower(power);
                }
            });
            powerItems.put(power, item);
            menu.add(item);
        }
        menu.addSeparator();
        openMedia.setEnabled(false);
        openMedia.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                askForMedia();
            }
        });
        menu.add(openMedia);
        menu.addMenuListener(new MenuListener() {
            @Override
            public void menuSelected(MenuEvent e) {
                refreshServerState();
            }

            @Override
            public void menuDeselected(MenuEvent e) {
            }

            @Override
            public void menuCanceled(MenuEvent e) {
            }
        });
        return menu;
    }

    private void refreshServerState() {
        inBackground(new Runnable() {
            @Override
            public void run() {
                ServerControl.State state = null;
                String problem = null;
                try {
                    state = server.state();
                } catch (IOException e) {
                    problem = e.getMessage();
                }
                final ServerControl.State answer = state;
                final String why = problem;
                SwingUtilities.invokeLater(new Runnable() {
                    @Override
                    public void run() {
                        serverState.setText(serverStateText(answer, why));
                        for (Map.Entry<ServerControl.Power, JMenuItem> item : powerItems.entrySet()) {
                            item.getValue().setEnabled(answer != null && answer.offers(item.getKey()));
                        }
                        openMedia.setEnabled(answer != null && answer.mediaAllowed);
                        mediaIndicator.setOpenAllowed(answer != null && answer.mediaAllowed);
                    }
                });
            }
        });
    }

    /** Asks the launcher what the virtual media window serves, twice a second while the console is open. */
    private void watchMedia() {
        Thread watcher = new Thread(new Runnable() {
            @Override
            public void run() {
                while (!closing) {
                    ServerControl.Media media = null;
                    String problem = null;
                    try {
                        media = server.mediaStatus();
                    } catch (IOException e) {
                        problem = e.getMessage();
                    }
                    final ServerControl.Media answer = media;
                    final String why = problem;
                    SwingUtilities.invokeLater(new Runnable() {
                        @Override
                        public void run() {
                            ServerControl.MappedImage released = mediaIndicator.setStatus(answer, why);
                            if (released != null) {
                                notice(MediaIndicator.releasedText(released));
                            }
                        }
                    });
                    try {
                        Thread.sleep(problem == null ? MEDIA_POLL_MILLIS : MEDIA_RETRY_MILLIS);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
            }
        }, "rac-media-status");
        watcher.setDaemon(true);
        watcher.start();
    }

    static String serverStateText(ServerControl.State state, String problem) {
        if (state == null) {
            return "No answer about the server: " + problem;
        }
        String power = state.on == null ? "The card does not say whether the server is on"
                : state.on ? "The server is on" : "The server is off";
        return state.powerAllowed ? power : power + "; this card user has no power control";
    }

    /**
     * The launcher asks the user first, in its own window. Another app's
     * window never shows over a full-screen one on macOS, so this one leaves
     * full screen first.
     */
    private void askForPower(final ServerControl.Power power) {
        setFullScreen(false);
        notice("Click " + power.title + " or Cancel in the Vasistas window.");
        inBackground(new Runnable() {
            @Override
            public void run() {
                try {
                    final boolean sent = server.setPower(power);
                    SwingUtilities.invokeLater(new Runnable() {
                        @Override
                        public void run() {
                            frame.toFront();
                            if (sent) {
                                notice(power.title + " sent to the server.");
                            }
                        }
                    });
                } catch (IOException e) {
                    failed(power.title, e.getMessage());
                }
            }
        });
    }

    /** HP's media window is another app's, so this one leaves full screen too. */
    private void askForMedia() {
        setFullScreen(false);
        inBackground(new Runnable() {
            @Override
            public void run() {
                try {
                    server.openMedia();
                    SwingUtilities.invokeLater(new Runnable() {
                        @Override
                        public void run() {
                            notice(mediaIndicator.windowOpen() ? "Bringing the virtual media window forward\u2026"
                                    : "Opening the virtual media window\u2026");
                        }
                    });
                } catch (IOException e) {
                    failed("Virtual Media", e.getMessage());
                }
            }
        });
    }

    private void failed(final String title, final String message) {
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                JOptionPane.showMessageDialog(frame, message, title, JOptionPane.ERROR_MESSAGE);
            }
        });
    }

    /** Calls to the launcher wait for it, and for the user when it asks them. */
    private static void inBackground(Runnable task) {
        Thread thread = new Thread(task, "rac-server-menu");
        thread.setDaemon(true);
        thread.start();
    }

    private Action command(final Command command, String name, KeyStroke key, String description) {
        Action action = new AbstractAction(name) {
            @Override
            public void actionPerformed(ActionEvent e) {
                perform(command, Boolean.TRUE.equals(getValue(Action.SELECTED_KEY)));
            }
        };
        action.putValue(Action.ACCELERATOR_KEY, key);
        action.putValue(Action.SHORT_DESCRIPTION, description);
        return action;
    }

    private Action toggle(Command command, String name, KeyStroke key, String description) {
        Action action = command(command, name, key, description);
        action.putValue(Action.SELECTED_KEY, Boolean.FALSE);
        return action;
    }

    private static boolean selected(Action action) {
        return Boolean.TRUE.equals(action.getValue(Action.SELECTED_KEY));
    }

    /** Toolbar buttons never take the keyboard from the console. */
    private static AbstractButton button(Action action, String label) {
        AbstractButton button = action.getValue(Action.SELECTED_KEY) != null ? new JToggleButton(action)
                : new JButton(action);
        button.setHideActionText(true);
        button.setText(label);
        button.setFocusable(false);
        return button;
    }

    private static JButton menuButton(String label, String description, final JPopupMenu menu) {
        final JButton button = new JButton(label + " \u25BE");
        button.setToolTipText(description);
        button.setFocusable(false);
        button.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                menu.show(button, 0, button.getHeight());
            }
        });
        return button;
    }

    private static Timer oneShot(int millis, ActionListener listener) {
        Timer timer = new Timer(millis, listener);
        timer.setRepeats(false);
        return timer;
    }

    /** Cmd+key on a Mac, with {@code extra} modifiers; none elsewhere, where Ctrl+key belongs to the remote. */
    private static KeyStroke shortcut(int keyCode, int extra) {
        return Settings.MAC ? KeyStroke.getKeyStroke(keyCode, InputEvent.META_DOWN_MASK | extra) : null;
    }
}
