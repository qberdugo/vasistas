package net.noumezon.rac;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;

/**
 * Finds a vendor KVM viewer already running on this computer. Each one listens
 * on port 8192; a new viewer for the same card and user asks it to come to the
 * front, then quits without a word.
 */
final class RunningViewer {
    static final int PORT = 8192;
    static final String GREETING = "AVCT - DupAppCheck";
    static final String CHECK = "CheckForDup";
    /** Must match no viewer's key, so the running one only answers. */
    static final String PROBE_KEY = "vasistas";

    private RunningViewer() {}

    static boolean exists() {
        return exists(PORT);
    }

    static boolean exists(int port) {
        Socket socket = new Socket();
        boolean greeted = false;
        try {
            socket.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 500);
            socket.setSoTimeout(1000);
            DataInputStream in = new DataInputStream(socket.getInputStream());
            greeted = GREETING.equals(in.readUTF());
            if (greeted) {
                DataOutputStream out = new DataOutputStream(socket.getOutputStream());
                out.writeUTF(CHECK);
                out.writeUTF(PROBE_KEY);
                out.flush();
                in.readUTF();
            }
        } catch (IOException e) {
            // The greeting alone tells; the rest lets the viewer end the exchange cleanly.
        } finally {
            try {
                socket.close();
            } catch (IOException ignored) {
                // Nothing to do.
            }
        }
        return greeted;
    }
}
