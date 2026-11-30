package net.noumezon.rac;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.URISyntaxException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Runs one viewer in its own JVM: legacy TLS settings stay out of this
 * process, and the vendor code's working directory (where it writes trace
 * files) is a private temporary folder deleted afterwards.
 */
final class ViewerProcess {
    /**
     * Turns on the virtual media viewer's own trace, which it reads from its
     * working directory. The key "LogErro" is spelled that way in its code.
     */
    static final String VENDOR_TRACE = String.join("\n",
            "LogToConsole=true",
            "LogToFile=false",
            "LogInfo=true",
            "LogErro=true",
            "LogError=true",
            "LogStack=true",
            "LogAssert=true",
            "");

    private ViewerProcess() {}

    static int run(Viewer viewer, Jnlp jnlp, List<File> jars, String java, List<String> jvmOptions,
            boolean vendorTrace, Log log) throws IOException, InterruptedException {
        return run(viewer, jnlp, jars, java, jvmOptions, vendorTrace, log, null);
    }

    /** With a {@code linkKey}, the viewer's standard input starts with the line that hands it the key. */
    static int run(Viewer viewer, Jnlp jnlp, List<File> jars, String java, List<String> jvmOptions,
            boolean vendorTrace, Log log, String linkKey) throws IOException, InterruptedException {
        File workDir = Files.createTempDirectory("vasistas-").toFile();
        final Process process;
        try {
            if (vendorTrace) {
                Files.write(new File(workDir, "trace.properties").toPath(),
                        VENDOR_TRACE.getBytes(Charset.forName("ISO-8859-1")));
            }
            List<String> command = new ArrayList<String>();
            command.add(java != null ? java : currentJava());
            if (Appearance.isMac()) {
                command.add("-Xdock:name=" + viewer.title);
                command.add("-Dapple.awt.application.name=" + viewer.title);
                if (Appearance.enabled()) {
                    command.addAll(Appearance.MAC_JVM_OPTIONS);
                }
            }
            command.add("-Djava.io.tmpdir=" + workDir.getAbsolutePath());
            command.addAll(jvmOptions);
            command.add("-cp");
            command.add(ownCodeLocation());
            command.add(ViewerMain.class.getName());
            for (File jar : jars) {
                command.add(jar.getAbsolutePath());
            }
            ProcessBuilder builder = new ProcessBuilder(command).directory(workDir).redirectErrorStream(true);
            builder.environment().remove("RAC_PASSWORD");
            process = builder.start();
        } catch (IOException e) {
            IO.deleteRecursively(workDir);
            throw e;
        }
        final File privateDir = workDir;
        Thread cleanup = new Thread(new Runnable() {
            @Override
            public void run() {
                stop(process, privateDir);
            }
        });
        Runtime.getRuntime().addShutdownHook(cleanup);
        try {
            OutputStream stdin = process.getOutputStream();
            try {
                if (linkKey != null) {
                    stdin.write(ControlLink.keyLine(linkKey));
                }
                stdin.write(jnlp.toXml().getBytes(Charset.forName("UTF-8")));
            } finally {
                stdin.close();
            }
            List<String> secrets = jnlp.secrets();
            if (linkKey != null) {
                secrets.add(linkKey);
            }
            Redactor redactor = new Redactor(secrets);
            BufferedReader out = new BufferedReader(new InputStreamReader(process.getInputStream(), Charset.defaultCharset()));
            for (String line; (line = out.readLine()) != null; ) {
                log.line(redactor.redact(line));
            }
            return process.waitFor();
        } finally {
            try {
                Runtime.getRuntime().removeShutdownHook(cleanup);
            } catch (IllegalStateException shuttingDown) {
                // The hook runs anyway.
            }
            stop(process, workDir);
        }
    }

    private static void stop(Process process, File workDir) {
        process.destroy();
        try {
            process.waitFor(3, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        IO.deleteRecursively(workDir);
    }

    static String currentJava() {
        String exe = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win") ? "java.exe" : "java";
        return new File(new File(System.getProperty("java.home"), "bin"), exe).getAbsolutePath();
    }

    private static String ownCodeLocation() throws IOException {
        try {
            return new File(ViewerMain.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getAbsolutePath();
        } catch (URISyntaxException e) {
            throw new IOException(e);
        }
    }
}
