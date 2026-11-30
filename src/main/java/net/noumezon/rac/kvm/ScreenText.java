package net.noumezon.rac.kvm;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;

/**
 * Reads the text on the remote screen, which only arrives as video. Uses the
 * system's text recognition (Vision) on macOS and Tesseract elsewhere.
 */
final class ScreenText {
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final long TIMEOUT_SECONDS = 60;
    private static final String MISREAD_TILDE = "[\"*'^`\u00A8\u00B0\u2018\u2019\u201C\u201D-]";
    /** {@code user@host:~/dir$}, as Debian and Ubuntu show it. */
    private static final Pattern HOME_PROMPT =
            Pattern.compile("^(\\S*@[\\w.-]+:)" + MISREAD_TILDE + "(?=(?:/\\S*)?[#$](?:\\s|$))");
    /** {@code [user@host ~]$}, as Fedora and Red Hat show it. */
    private static final Pattern BRACKETED_HOME_PROMPT =
            Pattern.compile("^(\\[\\S+@[\\w.-]+ )" + MISREAD_TILDE + "(?=\\][#$](?:\\s|$))");

    private static final String VISION_SCRIPT = String.join("\n",
            "ObjC.import('Foundation');",
            "ObjC.import('Vision');",
            "function run(argv) {",
            "  const handler = $.VNImageRequestHandler.alloc.initWithURLOptions(",
            "      $.NSURL.fileURLWithPath(argv[0]), $.NSDictionary.dictionary);",
            "  const request = $.VNRecognizeTextRequest.alloc.init;",
            "  request.recognitionLevel = 0;",
            "  request.usesLanguageCorrection = false;",
            "  const error = Ref();",
            "  if (!handler.performRequestsError($.NSArray.arrayWithObject(request), error)) {",
            "    throw new Error(error[0] ? error[0].localizedDescription.js : 'text recognition failed');",
            "  }",
            "  const lines = [];",
            "  for (let i = 0; i < request.results.count; i++) {",
            "    const found = request.results.objectAtIndex(i);",
            "    const box = found.boundingBox;",
            "    lines.push([box.origin.x, box.origin.y, box.size.width, box.size.height,",
            "        found.topCandidates(1).objectAtIndex(0).string.js].join('\\t'));",
            "  }",
            "  return lines.join('\\n');",
            "}",
            "");

    /** A line of text found on the screen; coordinates are fractions of the image, origin bottom left. */
    static final class Line {
        final double x;
        final double y;
        final double width;
        final double height;
        final String text;

        Line(double x, double y, double width, double height, String text) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
            this.text = text;
        }
    }

    private ScreenText() {}

    static String recognize(BufferedImage screen) throws IOException, InterruptedException {
        BufferedImage image = prepare(screen);
        // Only this user can open the folder: the screen may show secrets.
        File dir = Files.createTempDirectory("screen-text-").toFile();
        File png = new File(dir, "screen.png");
        try {
            ImageIO.write(image, "png", png);
            if (Settings.MAC) {
                return layout(vision(png), image.getWidth(), image.getHeight());
            }
            return tesseract(png);
        } finally {
            png.delete();
            dir.delete();
        }
    }

    /** Twice the size, dark text on light: what recognition engines read best. */
    static BufferedImage prepare(BufferedImage screen) {
        BufferedImage image = new BufferedImage(screen.getWidth() * 2, screen.getHeight() * 2, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(screen, 0, 0, image.getWidth(), image.getHeight(), null);
        g.dispose();
        long luminance = 0;
        int[] row = new int[image.getWidth()];
        for (int y = 0; y < image.getHeight(); y++) {
            image.getRGB(0, y, row.length, 1, row, 0, row.length);
            for (int rgb : row) {
                luminance += ((rgb >> 16) & 0xFF) * 3 + ((rgb >> 8) & 0xFF) * 6 + (rgb & 0xFF);
            }
        }
        boolean darkBackground = luminance / 10.0 / row.length / image.getHeight() < 128;
        if (darkBackground) {
            for (int y = 0; y < image.getHeight(); y++) {
                image.getRGB(0, y, row.length, 1, row, 0, row.length);
                for (int x = 0; x < row.length; x++) {
                    row[x] = ~row[x] | 0xFF000000;
                }
                image.setRGB(0, y, row.length, 1, row, 0, row.length);
            }
        }
        return image;
    }

    /** Puts recognized lines back in reading order, keeping their columns and blank rows for a monospaced screen. */
    static String layout(List<Line> found, int width, int height) {
        if (found.isEmpty()) {
            return "";
        }
        List<Double> charWidths = new ArrayList<Double>();
        List<Double> heights = new ArrayList<Double>();
        for (Line line : found) {
            heights.add(line.height * height);
            if (line.text.length() >= 3) {
                charWidths.add(line.width * width / line.text.length());
            }
        }
        double charWidth = charWidths.isEmpty() ? 16 : median(charWidths);
        double lineHeight = median(heights);
        List<Line> sorted = new ArrayList<Line>(found);
        Collections.sort(sorted, new Comparator<Line>() {
            @Override
            public int compare(Line a, Line b) {
                return Double.compare(b.y + b.height / 2, a.y + a.height / 2);
            }
        });
        List<List<Line>> rows = new ArrayList<List<Line>>();
        List<Double> centers = new ArrayList<Double>();
        for (Line line : sorted) {
            double center = (1 - line.y - line.height / 2) * height;
            if (rows.isEmpty() || Math.abs(center - centers.get(centers.size() - 1)) > lineHeight / 2) {
                rows.add(new ArrayList<Line>());
                centers.add(center);
            }
            rows.get(rows.size() - 1).add(line);
        }
        double pitch = rowPitch(centers, lineHeight);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < rows.size(); i++) {
            if (i > 0) {
                for (long blank = Math.round((centers.get(i) - centers.get(i - 1)) / pitch) - 1; blank > 0; blank--) {
                    out.append('\n');
                }
            }
            appendRow(out, rows.get(i), width, charWidth);
        }
        return out.toString();
    }

    /**
     * The distance from one text row to the next, from rows next to each
     * other. Two rows closer than three quarters of a line's height are not
     * both text rows: one is a box Vision drew across two.
     */
    private static double rowPitch(List<Double> centers, double lineHeight) {
        List<Double> gaps = new ArrayList<Double>();
        for (int i = 1; i < centers.size(); i++) {
            double gap = centers.get(i) - centers.get(i - 1);
            if (gap >= lineHeight * 0.75) {
                gaps.add(gap);
            }
        }
        if (gaps.isEmpty()) {
            return Double.MAX_VALUE;
        }
        double smallest = Collections.min(gaps);
        List<Double> adjacent = new ArrayList<Double>();
        for (double gap : gaps) {
            if (gap < smallest * 1.5) {
                adjacent.add(gap);
            }
        }
        double estimate = median(adjacent);
        double total = 0;
        long spanned = 0;
        for (double gap : gaps) {
            double rows = gap / estimate;
            long whole = Math.round(rows);
            if (whole >= 1 && Math.abs(rows - whole) < 0.25) {
                total += gap;
                spanned += whole;
            }
        }
        return spanned == 0 ? estimate : total / spanned;
    }

    private static void appendRow(StringBuilder out, List<Line> row, int width, double charWidth) {
        Collections.sort(row, new Comparator<Line>() {
            @Override
            public int compare(Line a, Line b) {
                return Double.compare(a.x, b.x);
            }
        });
        StringBuilder text = new StringBuilder();
        for (Line line : row) {
            int column = (int) Math.round(line.x * width / charWidth);
            if (text.length() > 0) {
                text.append(' ');
            }
            while (text.length() < column) {
                text.append(' ');
            }
            text.append(cleanUp(line.text));
        }
        out.append(text).append('\n');
    }

    /**
     * Console fonts have no slashed letters, only slashed or dotted zeros.
     * Their small tilde reads as a quote or an asterisk, which a shell
     * prompt's directory can't start with.
     */
    private static String cleanUp(String text) {
        String cleaned = text.replace('\u00D8', '0').replace('\u00F8', '0');
        cleaned = HOME_PROMPT.matcher(cleaned).replaceFirst("$1~");
        return BRACKETED_HOME_PROMPT.matcher(cleaned).replaceFirst("$1~");
    }

    private static double median(List<Double> values) {
        List<Double> sorted = new ArrayList<Double>(values);
        Collections.sort(sorted);
        return sorted.get(sorted.size() / 2);
    }

    private static List<Line> vision(File png) throws IOException, InterruptedException {
        File script = new File(png.getParentFile(), "read.js");
        try {
            OutputStream out = new FileOutputStream(script);
            try {
                out.write(VISION_SCRIPT.getBytes(UTF8));
            } finally {
                out.close();
            }
            String output = run(png.getParentFile(), "/usr/bin/osascript", "-l", "JavaScript",
                    script.getAbsolutePath(), png.getAbsolutePath());
            List<Line> lines = new ArrayList<Line>();
            for (String entry : output.split("\n")) {
                String[] parts = entry.split("\t", 5);
                if (parts.length == 5) {
                    try {
                        lines.add(new Line(Double.parseDouble(parts[0]), Double.parseDouble(parts[1]),
                                Double.parseDouble(parts[2]), Double.parseDouble(parts[3]), parts[4]));
                    } catch (NumberFormatException ignored) {
                        // Not a result line.
                    }
                }
            }
            return lines;
        } finally {
            script.delete();
        }
    }

    private static String tesseract(File png) throws IOException, InterruptedException {
        try {
            return run(png.getParentFile(), "tesseract", png.getAbsolutePath(), "stdout", "--psm", "6");
        } catch (IOException e) {
            if (e.getMessage() != null && e.getMessage().contains("Cannot run program")) {
                throw new IOException("Reading screen text needs Tesseract OCR: install the tesseract package.");
            }
            throw e;
        }
    }

    private static String run(File dir, String... command) throws IOException, InterruptedException {
        File errors = new File(dir, "errors.log");
        try {
            Process process = new ProcessBuilder(command).redirectError(errors).start();
            process.getOutputStream().close();
            byte[] output = readAll(process.getInputStream());
            if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                process.destroy();
                throw new IOException(command[0] + " took too long");
            }
            if (process.exitValue() != 0) {
                String message = new String(readAll(new FileInputStream(errors)), UTF8).trim();
                throw new IOException(command[0] + " failed" + (message.isEmpty() ? "" : ": " + message));
            }
            return new String(output, UTF8);
        } finally {
            errors.delete();
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) > 0; ) {
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        } finally {
            in.close();
        }
    }
}
