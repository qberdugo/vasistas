package net.noumezon.rac;

import java.awt.GraphicsEnvironment;
import java.io.Console;
import java.io.File;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.NoRouteToHostException;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import net.noumezon.rac.kvm.ModernConsole;

/** Command line entry point. */
public final class Main {
    private static final int DEFAULT_WAIT_MINUTES = 15;
    private static final long QUICK_EXIT_NANOS = TimeUnit.SECONDS.toNanos(30);
    /** Set by the launcher of the app package.sh builds. */
    private static final String PACKAGED_PROPERTY = "jpackage.app-version";
    /** The name macOS shows for this app, read when AWT starts; otherwise the main class's, "Main". */
    private static final String APP_NAME_PROPERTY = "apple.awt.application.name";

    private static final String USAGE = String.join("\n",
            "Usage: vasistas COMMAND [OPTIONS]",
            "",
            "Commands:",
            "  kvm      Open the remote console of an HP MicroServer Gen7 Remote Access Card",
            "  vmedia   Open the virtual media window (mount ISO or floppy images)",
            "  cert     Show the certificate the card presents over HTTPS and the key saved for it",
            "  secure   Give the card a key of its own: the card makes the key, this app issues",
            "           its certificate and saves the key as verified (asks before each change;",
            "           the card restarts, the server keeps running)",
            "  forget   Forget the key saved for a card, for example after a factory reset",
            "  encryption [status|on|off]",
            "           Show, or change, whether the console and virtual media viewers encrypt",
            "           their connections (asks before a change)",
            "  jars     Download the card's viewer jars, or import copies you already have",
            "  probe    Sign in once and save the card's own launch and power page code, so",
            "           this client can copy those requests (only reads pages, then signs out)",
            "  help     Show this help",
            "",
            "Started with no command and no terminal, as the packaged app is, it asks in a window",
            "for the card's address and the viewer to open.",
            "",
            "The app reaches the card over HTTPS (TLS 1.0 with forward secrecy, the best the card",
            "speaks) and accepts only the key saved for it, in the known-cards file of",
            KnownCards.defaultFile().getParent() + " (or RAC_CONFIG). The first connection saves",
            "the key the card presents; 'secure' replaces it with a verified one. Verified means",
            "the app is talking to the real card, not that requests cannot be tampered with: the",
            "card accepts insecure TLS renegotiation (CVE-2009-3555), so someone on your network",
            "could slip a request in ahead of the app's. A card with no HTTPS port is reached",
            "over plain HTTP, unencrypted.",
            "",
            "Options for kvm and vmedia:",
            "  --host HOST          Address of the card (or set RAC_HOST); https://HOST:PORT also",
            "                       names its HTTPS port, and http://HOST uses plain HTTP, unencrypted",
            "  --user NAME          The card user (or set RAC_USER). The password is asked on",
            "                       the terminal without echo, or in a window, or taken from",
            "                       RAC_PASSWORD. The app signs in, opens the viewer, and signs",
            "                       out when it closes.",
            "  --wait [MINUTES]     Do not sign in: launch the next JNLP saved in your downloads",
            "                       folder (waits up to " + DEFAULT_WAIT_MINUTES + " minutes). Start this, then click the",
            "                       launch button in the card's web page.",
            "  --jnlp FILE          Launch a JNLP file downloaded from the card (- for stdin)",
            "  --downloads DIR      Folder watched by --wait (default: ~/Downloads)",
            "  --ask                Drop the JNLP's one-time login: the viewer asks for one",
            "  --remote-layout ID   Keyboard layout of the remote machine: us, fr, de or uk",
            "                       (also in the console's Keyboard menu)",
            "  --console modern     Show the console in this app's own window, around HP's",
            "                       session (or set RAC_CONSOLE=modern). Signed in, its Server",
            "                       menu has power, which this app confirms each time, and",
            "                       virtual media. --console classic keeps HP's window, the",
            "                       default for now",
            "  --java PATH          Java runtime for the viewer: a java executable of Java 21",
            "                       or newer (or set RAC_JAVA; default: the Java running this",
            "                       app)",
            "  --debug              Show the errors the viewer hides, such as the cause of",
            "                       \"Connection failed.\", and save them in the cache's logs folder",
            "  --cache DIR          Where the jars are kept (or set RAC_CACHE)",
            "",
            "Options for secure:",
            "  --host HOST, --user NAME   As above",
            "  --cn NAME, --org NAME, --unit NAME, --city NAME, --state NAME, --country CC,",
            "  --email ADDRESS      Names in the card's certificate (defaults: the card's address,",
            "                       Vasistas, Remote Access Card, Home, Home, your region)",
            "  --yes                Do not ask before each change",
            "",
            "Options for encryption:",
            "  --host HOST, --user NAME   As for kvm",
            "  --console, --media   Change only the console's, or only virtual media's, setting",
            "  --yes                Do not ask before the change",
            "",
            "Options for cert and forget:",
            "  --host HOST          Address of the card",
            "",
            "Options for jars:",
            "  --host HOST          Address of the card",
            "  --refresh            Download the jars again",
            "  --import FILE...     Copy avctKVM.jar or avctVM.jar files into the cache",
            "",
            "Options for probe:",
            "  --host HOST, --user NAME   As for kvm",
            "");

    private Main() {}

    public static void main(String[] args) {
        if (System.getProperty(APP_NAME_PROPERTY) == null) {
            System.setProperty(APP_NAME_PROPERTY, "Vasistas");
        }
        try {
            System.exit(run(args));
        } catch (UsageException e) {
            System.err.println("vasistas: " + e.getMessage());
            System.err.println("Run 'vasistas help' for usage.");
            System.exit(2);
        } catch (Exception e) {
            System.err.println("vasistas: " + e.getMessage());
            System.exit(1);
        }
    }

    static int run(String[] args) throws Exception {
        if (args.length == 0 && System.console() == null && !GraphicsEnvironment.isHeadless()) {
            return fromStartWindow();
        }
        if (args.length == 0 || Arrays.asList("help", "--help", "-h").contains(args[0])) {
            System.out.print(USAGE);
            return 0;
        }
        if (args[0].equals("encryption")) {
            boolean action = args.length > 1 && !args[1].startsWith("-");
            return encryption(action ? args[1] : "status",
                    Options.parse(Arrays.copyOfRange(args, action ? 2 : 1, args.length)));
        }
        Options options = Options.parse(Arrays.copyOfRange(args, 1, args.length));
        if (args[0].equals(Viewer.KVM.command)) {
            return launch(Viewer.KVM, options);
        }
        if (args[0].equals(Viewer.VMEDIA.command)) {
            return launch(Viewer.VMEDIA, options);
        }
        if (args[0].equals("jars")) {
            return jars(options);
        }
        if (args[0].equals("probe")) {
            return probe(options);
        }
        if (args[0].equals("cert")) {
            return cert(options);
        }
        if (args[0].equals("secure")) {
            return secure(options);
        }
        if (args[0].equals("forget")) {
            return forget(options);
        }
        throw new UsageException("unknown command " + args[0]);
    }

    /**
     * Started with no command and no terminal, as a double-clicked app is:
     * asks in a window, and shows there what went wrong, since nobody reads
     * this app's standard error then.
     */
    private static int fromStartWindow() {
        Appearance.install();
        StartWindow.Transcript transcript = StartWindow.Transcript.install();
        String problem = null;
        while (true) {
            String[] command = StartWindow.ask(problem);
            if (command == null) {
                return 0;
            }
            transcript.clear();
            long started = System.nanoTime();
            String failure = null;
            try {
                if (run(command) == 0 && System.nanoTime() - started >= QUICK_EXIT_NANOS) {
                    return 0;
                }
            } catch (Exception e) {
                failure = e.getMessage() != null ? e.getMessage() : e.toString();
            }
            List<String> lines = new ArrayList<String>(transcript.last(StartWindow.LINES_SHOWN));
            if (failure != null) {
                lines.add(failure);
            }
            problem = lines.isEmpty() ? "The window closed right away." : String.join("\n", lines);
        }
    }

    private static int probe(Options options) throws Exception {
        Card card = options.card();
        checkRoute(card);
        Endpoint endpoint = Endpoint.resolve(card, options.knownCards(), Log.STDERR);
        SignInDialog.Credentials credentials = credentials(options, card,
                "This reads the card's web pages, as your browser shows them, then signs out.");
        if (credentials == null) {
            Log.STDERR.line("Cancelled: nothing was read.");
            return 1;
        }
        try {
            File out = Probe.run(endpoint, credentials.user, credentials.password, options.cacheRoot(), Log.STDERR);
            Log.STDERR.line("Signed out. The card's pages, with secrets masked, are in " + out);
            return 0;
        } finally {
            credentials.clear();
        }
    }

    /** Shows what the card presents over HTTPS, without saving anything. Exits with 3 on a key mismatch. */
    private static int cert(Options options) throws Exception {
        Card card = options.card();
        checkRoute(card);
        KnownCards known = options.knownCards();
        KnownCards.Entry saved = known.get(card.host);
        int[] ports = card.httpsPort > 0 ? new int[] {card.httpsPort}
                : saved != null ? new int[] {saved.port} : Endpoint.HTTPS_PORTS;
        CardTls.Presented presented = null;
        int port = -1;
        IOException last = null;
        for (int candidate : ports) {
            try {
                presented = CardTls.peek(card.host, candidate, 5000);
                port = candidate;
                break;
            } catch (IOException e) {
                last = e;
            }
        }
        if (presented == null) {
            throw new IOException("the card answers no HTTPS on port " + Arrays.toString(ports)
                    + (last == null ? "" : ": " + last.getMessage()));
        }
        String pin = Certificates.pin(presented.certificate);
        System.out.println("The card at " + card.host + " presents, on HTTPS port " + port + " (" + presented.protocol
                + ", " + presented.suite + "):");
        System.out.println(Certificates.describe(presented.certificate));
        if (saved == null) {
            System.out.println("No key is saved for it yet: the next connection saves this one, as first-use.");
            return 0;
        }
        if (saved.pin.equals(pin)) {
            System.out.println("This is the key saved for it on " + saved.date + " (" + saved.status + ").");
            if (saved.verified()) {
                System.out.println(Endpoint.VERIFIED_MEANS);
            }
            return 0;
        }
        System.out.println("This is NOT the key saved for it on " + saved.date + " (" + saved.status + "): "
                + saved.pin + ".\nThe app refuses to connect to it; 'vasistas forget --host " + card.host
                + "' removes the saved key if you know why it changed.");
        return 3;
    }

    private static int secure(Options options) throws Exception {
        Card card = options.card();
        if (card.plainHttp) {
            throw new UsageException("secure works over HTTPS: give the card's address without http://");
        }
        Enrollment.Subject subject = options.subject(card);
        try {
            subject.validate();
        } catch (IllegalArgumentException e) {
            throw new UsageException(e.getMessage());
        }
        checkRoute(card);
        KnownCards known = options.knownCards();
        Endpoint endpoint = Endpoint.resolve(card, known, Log.STDERR);
        if (!endpoint.encrypted()) {
            throw new IOException("the card answers no HTTPS, so it would not use a new key");
        }
        if (endpoint.key.verified()) {
            Log.STDERR.line("The card already has a key this app gave it on " + endpoint.key.date
                    + "; this replaces it with a new one.");
        }
        WebSession session = signIn(options, endpoint,
                "This gives the card a key of its own and a certificate for it. It asks before each change.");
        if (session == null) {
            Log.STDERR.line("Cancelled: nothing was changed.");
            return 1;
        }
        try {
            KnownCards.Entry entry = new Enrollment(session, known, questions(options), Log.STDERR).run(subject);
            return entry == null ? 1 : 0;
        } finally {
            session.close();
        }
    }

    private static int forget(Options options) throws Exception {
        Card card = options.card();
        KnownCards known = options.knownCards();
        KnownCards.Entry removed = known.remove(card.host);
        if (removed == null) {
            Log.STDERR.line("No key was saved for " + card.host + " in " + known.file + ".");
            return 0;
        }
        Log.STDERR.line("Forgot the key saved for " + card.host + " on " + removed.date + " (" + removed.status + ", "
                + removed.pin + "). The next connection saves the key the card presents then.");
        return 0;
    }

    private static int encryption(String action, Options options) throws Exception {
        if (!Arrays.asList("status", "on", "off").contains(action)) {
            throw new UsageException("encryption takes status, on or off, not " + action);
        }
        Card card = options.card();
        checkRoute(card);
        Endpoint endpoint = Endpoint.resolve(card, options.knownCards(), Log.STDERR);
        boolean change = !action.equals("status");
        WebSession session = signIn(options, endpoint, change
                ? "This changes whether the card's viewers encrypt their connections. It asks first."
                : "This reads whether the card's viewers encrypt their connections, then signs out.");
        if (session == null) {
            Log.STDERR.line("Cancelled: nothing was " + (change ? "changed." : "read."));
            return 1;
        }
        try {
            ViewerSettings now = ViewerSettings.read(session);
            if (!change) {
                System.out.println(now.describe());
                return 0;
            }
            boolean on = action.equals("on");
            boolean both = options.console == options.media;
            ViewerSettings wanted = now.withEncryption(both || options.console ? on : null,
                    both || options.media ? on : null);
            if (wanted.consoleEncrypted() == now.consoleEncrypted() && wanted.mediaEncrypted() == now.mediaEncrypted()) {
                System.out.println("Nothing to change.\n" + now.describe());
                return 0;
            }
            String which = both ? "console and virtual media encryption"
                    : options.console ? "console encryption" : "virtual media encryption";
            String effect = !on
                    ? "The viewers then send the screen, keyboard, mouse and disk images unencrypted on your network."
                    : "The viewers then encrypt their connections with TLS 1.0 and 3DES, the best HP's viewers know"
                    + (endpoint.key == null ? ", but no key is saved for the card to check."
                            : ", and accept only the card's saved key.")
                    + " They refuse the anonymous encryption HP's viewers try first, which cannot tell the card from"
                    + " an impostor: should the card offer only that, they fail to connect, and turning encryption"
                    + " off again brings them back. Each viewer says what its connection got.";
            if (!questions(options).confirm("Turn " + action + " " + which + " on the card",
                    "The card's vKVM & vMedia page then shows:\n" + wanted.describe() + "\n" + effect)) {
                Log.STDERR.line("Nothing was changed.");
                return 1;
            }
            wanted.write(session);
            ViewerSettings after = ViewerSettings.read(session);
            System.out.println(after.describe());
            if (after.consoleEncrypted() != wanted.consoleEncrypted() || after.mediaEncrypted() != wanted.mediaEncrypted()) {
                throw new IOException("the card accepted the change but still reports the settings above");
            }
            return 0;
        } finally {
            session.close();
        }
    }

    /** Asks on the terminal, else in a window; --yes skips the questions. */
    static Enrollment.Questions questions(final Options options) {
        return new Enrollment.Questions() {
            @Override
            public boolean confirm(String action, String details) throws IOException {
                Log.STDERR.line(action + ":\n  " + details.replace("\n", "\n  "));
                if (options.yes) {
                    Log.STDERR.line("Going ahead (--yes).");
                    return true;
                }
                Console console = System.console();
                if (console != null) {
                    String answer = console.readLine("%s? Type yes to go ahead: ", action);
                    return answer != null && answer.trim().equalsIgnoreCase("yes");
                }
                if (GraphicsEnvironment.isHeadless()) {
                    throw new IOException("run this in a terminal so it can ask before changing the card,"
                            + " or pass --yes");
                }
                return ConfirmDialog.ask(null, action, details);
            }
        };
    }

    /** Signs in through {@code endpoint}. Null when the user cancels the sign-in window. */
    private static WebSession signIn(Options options, Endpoint endpoint, String purpose) throws IOException {
        SignInDialog.Credentials credentials = credentials(options, endpoint.card, purpose);
        if (credentials == null) {
            return null;
        }
        try {
            Log.STDERR.line("Signing in to " + endpoint.card + " (" + endpoint.security() + ")...");
            return WebSession.login(endpoint, credentials.user, credentials.password);
        } finally {
            credentials.clear();
        }
    }

    /**
     * From RAC_USER and RAC_PASSWORD, else asked on the terminal without echo,
     * else in a window. Null when the user cancels the window.
     */
    static SignInDialog.Credentials credentials(Options options, Card card, String purpose) throws IOException {
        String user = options.user != null ? options.user : System.getenv("RAC_USER");
        user = user == null ? null : user.trim();
        String password = System.getenv("RAC_PASSWORD");
        if (user != null && !user.isEmpty() && password != null && !password.isEmpty()) {
            return new SignInDialog.Credentials(user, password.toCharArray());
        }
        Console console = System.console();
        if (console != null) {
            if (user == null || user.isEmpty()) {
                String typed = console.readLine("User name on the card: ");
                user = typed == null ? "" : typed.trim();
            }
            if (user.isEmpty()) {
                throw new IOException("no user name given");
            }
            char[] typed = console.readPassword("Password of %s on %s (not shown): ", user, card);
            if (typed == null || typed.length == 0) {
                throw new IOException("no password given");
            }
            return new SignInDialog.Credentials(user, typed);
        }
        if (GraphicsEnvironment.isHeadless()) {
            throw new IOException("run this in a terminal so it can ask for the password, or set RAC_USER and RAC_PASSWORD");
        }
        return SignInDialog.ask(null, card, user, purpose);
    }

    private static int launch(Viewer viewer, Options options) throws Exception {
        Card card = options.card();
        // Refuses a Java too old for the viewer before asking for the password.
        options.java();
        checkRoute(card);
        VendorJars jars = new VendorJars(options.cacheRoot(), card);
        boolean signIn = options.jnlp == null && !options.wait;
        Endpoint endpoint = signIn || !jars.has(viewer)
                ? Endpoint.resolve(card, options.knownCards(), Log.STDERR)
                : null;
        File jar = jars.ensure(viewer, false, endpoint, Log.STDERR);
        if (viewer == Viewer.KVM && RunningViewer.exists()) {
            Log.STDERR.line("Note: a RAC console is already open on this computer. If it shows this card, close it"
                    + " first: the HP viewer would only bring it to the front and quit.");
        }
        WebSession session = null;
        byte[] data;
        if (options.jnlp != null) {
            data = options.jnlp.equals("-")
                    ? IO.readAll(System.in, Jnlp.MAX_SIZE)
                    : IO.readFile(new File(options.jnlp), Jnlp.MAX_SIZE);
        } else if (!signIn) {
            File downloads = options.downloads != null
                    ? new File(options.downloads)
                    : new File(System.getProperty("user.home"), "Downloads");
            Log.STDERR.line("Waiting up to " + options.waitMinutes + " min for a new JNLP in " + downloads
                    + ": click " + viewer.launchControl + " in the card's web page (http://" + card + "/).");
            DownloadWatcher.Found found = DownloadWatcher.await(downloads, viewer, options.waitMinutes * 60000L);
            if (found == null) {
                throw new IOException("no new " + viewer.jar + " JNLP after " + options.waitMinutes + " minutes");
            }
            Log.STDERR.line("Launching from " + found.file.getName());
            data = found.data;
        } else {
            session = signIn(options, endpoint, "This signs in to open the " + viewer.title
                    + ", and signs out when it closes.");
            if (session == null) {
                Log.STDERR.line("Cancelled.");
                return 1;
            }
            try {
                data = new CardClient(session).launchFile(viewer);
            } catch (IOException e) {
                session.close();
                throw e;
            }
        }
        LauncherControls controls = session != null && viewer == Viewer.KVM
                && "modern".equals(options.consoleWindow()) ? consoleControls(options, jars, endpoint, session) : null;
        try {
            return launch(viewer, options, jar, data, session, controls);
        } finally {
            if (controls != null) {
                controls.close();
            }
            if (session != null) {
                session.close();
            }
        }
    }

    /**
     * What the modern console's Server menu does, with this process's sign-in:
     * power, confirmed each time in a window of this process, and the virtual
     * media window, which this process opens as the vmedia command does.
     */
    private static LauncherControls consoleControls(final Options options, final VendorJars jars,
            final Endpoint endpoint, final WebSession session) throws UsageException {
        LauncherControls.Confirmation confirmation = new LauncherControls.Confirmation() {
            @Override
            public boolean confirm(String action, String details, String go) throws IOException {
                if (GraphicsEnvironment.isHeadless()) {
                    throw new IOException("This app has no display to ask on, so it sends no power command.");
                }
                Log.STDERR.line(action + "? Asking in a window.");
                return ConfirmDialog.ask(null, action, details, go);
            }
        };
        LauncherControls.MediaWindow media = new LauncherControls.MediaWindow() {
            @Override
            public void run(LauncherControls controls) throws Exception {
                File jar = jars.ensure(Viewer.VMEDIA, false, endpoint, Log.STDERR);
                launch(Viewer.VMEDIA, options, jar, new CardClient(session).launchFile(Viewer.VMEDIA), session,
                        controls);
            }
        };
        return new LauncherControls(options.card().toString(), new CardApi(session), confirmation, media,
                Log.STDERR);
    }

    /**
     * The viewer JVM options for the modern console. On a Mac its full screen
     * is the native one, which Java keeps in a package it only opens on
     * request.
     */
    static List<String> modernConsoleOptions(boolean mac) {
        List<String> options = new ArrayList<String>();
        options.add("-D" + ModernConsole.PROPERTY + "=modern");
        if (mac) {
            options.add("--add-exports=java.desktop/com.apple.eawt=ALL-UNNAMED");
        }
        return options;
    }

    /**
     * With {@code controls}, the viewer reaches them through a {@link ControlLink}:
     * the console for its Server menu, the media window only to report what it serves.
     */
    private static int launch(Viewer viewer, Options options, File jar, byte[] data, WebSession session,
            LauncherControls controls) throws Exception {
        Jnlp jnlp;
        try {
            jnlp = Jnlp.parse(data);
        } finally {
            Arrays.fill(data, (byte) 0);
        }
        if (jnlp.viewer() != viewer) {
            throw new IOException("this JNLP starts " + jnlp.mainClass + ", not " + viewer.mainClass);
        }
        jnlp.checkSource(options.card(), viewer);
        if (options.ask) {
            jnlp = jnlp.withoutCredentials();
        }
        List<String> jvmOptions = new ArrayList<String>();
        if (options.remoteLayout != null) {
            jvmOptions.add("-Drac.remote.layout=" + options.remoteLayout);
        }
        KnownCards.Entry key = options.card().plainHttp ? null : options.knownCards().get(options.card().host);
        if (key != null) {
            jvmOptions.add("-D" + ViewerMain.PIN_PROPERTY + "=" + key.pin);
        }
        String java = options.java();
        if (viewer == Viewer.KVM && "modern".equals(options.consoleWindow())) {
            jvmOptions.addAll(modernConsoleOptions(Appearance.isMac()));
        }
        Log report = Log.STDERR;
        Log output = Log.STDERR;
        FileLog debugLog = null;
        if (options.debug) {
            jvmOptions.addAll(ExceptionTrace.JVM_OPTIONS);
            debugLog = FileLog.create(new File(options.cacheRoot(), "logs"), viewer.command, Log.STDERR);
            report = debugLog;
            output = new ExceptionTrace(debugLog);
        }
        KeepAlive keepAlive = null;
        ControlLink.Listener link = null;
        try {
            long started = System.nanoTime();
            int code;
            try {
                if (controls != null) {
                    link = viewer == Viewer.VMEDIA ? ControlLink.listenForMedia(controls, report)
                            : ControlLink.listen(controls, report);
                    jvmOptions.add("-D" + ControlLink.PORT_PROPERTY + "=" + link.port);
                }
                keepAlive = session == null ? null : new KeepAlive(session, KeepAlive.PERIOD_MILLIS, report);
                code = ViewerProcess.run(viewer, jnlp, Collections.singletonList(jar), java, jvmOptions,
                        options.debug, output, link == null ? null : link.key);
            } finally {
                if (keepAlive != null) {
                    keepAlive.close();
                }
                if (link != null) {
                    link.close();
                }
            }
            boolean quick = System.nanoTime() - started < QUICK_EXIT_NANOS;
            if (code != 0) {
                report.line("The viewer exited with code " + code
                        + (options.debug ? "." : "; --debug shows the errors it does not report."));
            } else if (viewer == Viewer.KVM && quick && RunningViewer.exists()) {
                report.line("The viewer quit because a console for this card is already open on this computer"
                        + " (the HP viewer brings that window to the front instead). Close it, then launch again.");
            } else if (viewer == Viewer.VMEDIA && quick) {
                report.line("The virtual media window closed right away. Unless you closed it, the HP viewer quit"
                        + " on an error it does not show" + (options.debug ? ": its trace is above."
                                : ". Run again with --debug to see it."));
            }
            return code;
        } finally {
            if (debugLog != null) {
                debugLog.close();
                Log.STDERR.line("This output is saved in " + debugLog.file);
            }
        }
    }

    /**
     * Fails before the user clicks anything when the card cannot be reached at
     * all. On macOS, that is usually the Local Network privacy setting of the
     * app the command runs in; the viewer would only say "Connection failed."
     */
    private static void checkRoute(Card card) throws IOException {
        Socket socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(card.host, card.port < 0 ? 80 : card.port), 5000);
        } catch (NoRouteToHostException e) {
            String blocked = System.getProperty(PACKAGED_PROPERTY) != null ? "Vasistas"
                    : "the app you run this command in (for example Cursor or Terminal)";
            String hint = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac")
                    ? " If your browser opens its page, macOS is blocking local network access for " + blocked
                            + ": allow it under System Settings > Privacy & Security > Local Network, then try again."
                    : " Check that it is on and reachable from this computer.";
            throw new IOException("no route to the card at " + card + "." + hint);
        } catch (IOException e) {
            // The viewer reports other failures itself.
        } finally {
            socket.close();
        }
    }

    private static int jars(Options options) throws Exception {
        Card card = options.card();
        VendorJars jars = new VendorJars(options.cacheRoot(), card);
        if (!options.imports.isEmpty()) {
            for (String path : options.imports) {
                Viewer viewer = jars.importJar(new File(path), Log.STDERR);
                Log.STDERR.line("Imported " + viewer.jar + " for " + card);
            }
            return 0;
        }
        Endpoint endpoint = null;
        for (Viewer viewer : Viewer.values()) {
            if (endpoint == null && (options.refresh || !jars.has(viewer))) {
                endpoint = Endpoint.resolve(card, options.knownCards(), Log.STDERR);
            }
            File jar = jars.ensure(viewer, options.refresh, endpoint, Log.STDERR);
            Log.STDERR.line(viewer.jar + ": " + jar);
        }
        return 0;
    }

    static final class UsageException extends Exception {
        UsageException(String message) {
            super(message);
        }
    }

    static final class Options {
        String host;
        String user;
        String jnlp;
        String downloads;
        String javaPath;
        String cache;
        String remoteLayout;
        /** "modern" or "classic", from --console; null to follow RAC_CONSOLE. */
        String consoleWindow;
        int waitMinutes = DEFAULT_WAIT_MINUTES;
        boolean wait;
        boolean ask;
        boolean debug;
        boolean refresh;
        boolean yes;
        boolean console;
        boolean media;
        String commonName;
        String organization;
        String unit;
        String city;
        String state;
        String country;
        String email;
        final List<String> imports = new ArrayList<String>();

        static Options parse(String[] args) throws UsageException {
            Options o = new Options();
            for (int i = 0; i < args.length; i++) {
                String a = args[i];
                if (a.equals("--host")) {
                    o.host = value(args, ++i, a);
                } else if (a.equals("--user")) {
                    o.user = value(args, ++i, a);
                } else if (a.equals("--jnlp")) {
                    o.jnlp = value(args, ++i, a);
                } else if (a.equals("--wait")) {
                    o.wait = true;
                    if (i + 1 < args.length && args[i + 1].matches("\\d+")) {
                        o.waitMinutes = Integer.parseInt(args[++i]);
                    }
                } else if (a.equals("--yes")) {
                    o.yes = true;
                } else if (a.equals("--console")) {
                    if (i + 1 < args.length && args[i + 1].matches("(?i)modern|classic")) {
                        o.consoleWindow = args[++i].toLowerCase(Locale.ROOT);
                    } else {
                        o.console = true;
                    }
                } else if (a.equals("--media")) {
                    o.media = true;
                } else if (a.equals("--cn")) {
                    o.commonName = value(args, ++i, a);
                } else if (a.equals("--org")) {
                    o.organization = value(args, ++i, a);
                } else if (a.equals("--unit")) {
                    o.unit = value(args, ++i, a);
                } else if (a.equals("--city")) {
                    o.city = value(args, ++i, a);
                } else if (a.equals("--state")) {
                    o.state = value(args, ++i, a);
                } else if (a.equals("--country")) {
                    o.country = value(args, ++i, a).toUpperCase(Locale.ROOT);
                } else if (a.equals("--email")) {
                    o.email = value(args, ++i, a);
                } else if (a.equals("--downloads")) {
                    o.downloads = value(args, ++i, a);
                } else if (a.equals("--ask")) {
                    o.ask = true;
                } else if (a.equals("--debug")) {
                    o.debug = true;
                } else if (a.equals("--remote-layout")) {
                    o.remoteLayout = value(args, ++i, a);
                    if (!o.remoteLayout.matches("(?i)us|fr|de|uk")) {
                        throw new UsageException("unknown remote layout " + o.remoteLayout + " (use us, fr, de or uk)");
                    }
                } else if (a.equals("--java")) {
                    o.javaPath = value(args, ++i, a);
                } else if (a.equals("--cache")) {
                    o.cache = value(args, ++i, a);
                } else if (a.equals("--refresh")) {
                    o.refresh = true;
                } else if (a.equals("--import")) {
                    while (i + 1 < args.length && !args[i + 1].startsWith("--")) {
                        o.imports.add(args[++i]);
                    }
                    if (o.imports.isEmpty()) {
                        throw new UsageException("--import needs at least one jar file");
                    }
                } else {
                    throw new UsageException("unknown option " + a);
                }
            }
            return o;
        }

        /** "modern" or "classic", from --console or else RAC_CONSOLE; null for the default, HP's window. */
        String consoleWindow() throws UsageException {
            return consoleWindow(consoleWindow, System.getenv("RAC_CONSOLE"));
        }

        static String consoleWindow(String option, String environment) throws UsageException {
            if (option != null) {
                return option;
            }
            if (environment == null || environment.trim().isEmpty()) {
                return null;
            }
            String style = environment.trim().toLowerCase(Locale.ROOT);
            if (!style.equals("modern") && !style.equals("classic")) {
                throw new UsageException("RAC_CONSOLE must be modern or classic, not " + environment.trim());
            }
            return style;
        }

        Card card() throws UsageException {
            String spec = host != null ? host : System.getenv("RAC_HOST");
            if (spec == null || spec.trim().isEmpty()) {
                throw new UsageException("give the card's address with --host (or set RAC_HOST)");
            }
            try {
                return Card.parse(spec);
            } catch (IllegalArgumentException e) {
                throw new UsageException(e.getMessage());
            }
        }

        File cacheRoot() {
            return cache != null ? new File(cache) : VendorJars.defaultCacheRoot();
        }

        KnownCards knownCards() {
            return new KnownCards(KnownCards.defaultFile());
        }

        Enrollment.Subject subject(Card card) {
            Enrollment.Subject subject = Enrollment.Subject.defaults(card);
            subject.commonName = commonName != null ? commonName : subject.commonName;
            subject.organization = organization != null ? organization : subject.organization;
            subject.unit = unit != null ? unit : subject.unit;
            subject.locality = city != null ? city : subject.locality;
            subject.state = state != null ? state : subject.state;
            subject.country = country != null ? country : subject.country;
            subject.email = email != null ? email : subject.email;
            return subject;
        }

        /** The viewer's java executable, or null for the one running this app. */
        String java() throws UsageException {
            String java = javaPath != null ? javaPath : System.getenv("RAC_JAVA");
            if (java == null || java.isEmpty()) {
                return null;
            }
            String tooOld = JavaRuntime.tooOld(java);
            if (tooOld != null) {
                throw new UsageException(tooOld);
            }
            return java;
        }

        private static String value(String[] args, int i, String option) throws UsageException {
            if (i >= args.length) {
                throw new UsageException(option + " needs a value");
            }
            return args[i];
        }
    }
}
