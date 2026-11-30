package net.noumezon.rac;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class RunningViewerTest {
    private RunningViewerTest() {}

    static void testRecognizesViewerWithoutMatchingIt() throws Exception {
        final ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
        final List<String> received = Collections.synchronizedList(new ArrayList<String>());
        Thread viewer = serve(server, new Session() {
            @Override
            public void run(Socket socket) throws IOException {
                DataInputStream in = new DataInputStream(socket.getInputStream());
                DataOutputStream out = new DataOutputStream(socket.getOutputStream());
                out.writeUTF(RunningViewer.GREETING);
                received.add(in.readUTF());
                received.add(in.readUTF());
                out.writeUTF("DupNotFound");
            }
        });
        try {
            Check.isTrue(RunningViewer.exists(server.getLocalPort()), "viewer found");
            viewer.join(5000);
            Check.equal("[" + RunningViewer.CHECK + ", " + RunningViewer.PROBE_KEY + "]", received.toString());
        } finally {
            server.close();
        }
    }

    static void testIgnoresOtherServices() throws Exception {
        final ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
        Thread web = serve(server, new Session() {
            @Override
            public void run(Socket socket) throws IOException {
                OutputStream out = socket.getOutputStream();
                out.write("HTTP/1.0 400 Bad Request\r\n\r\n".getBytes(Charset.forName("US-ASCII")));
                out.flush();
            }
        });
        try {
            Check.isTrue(!RunningViewer.exists(server.getLocalPort()), "an HTTP server is no viewer");
            web.join(5000);
        } finally {
            server.close();
        }
    }

    static void testNothingListening() throws Exception {
        ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
        int port = server.getLocalPort();
        server.close();
        Check.isTrue(!RunningViewer.exists(port), "closed port");
    }

    private interface Session {
        void run(Socket socket) throws IOException;
    }

    private static Thread serve(final ServerSocket server, final Session session) {
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Socket socket = server.accept();
                    try {
                        session.run(socket);
                    } finally {
                        socket.close();
                    }
                } catch (IOException ignored) {
                    // The test reports what the client saw.
                }
            }
        });
        thread.setDaemon(true);
        thread.start();
        return thread;
    }
}
