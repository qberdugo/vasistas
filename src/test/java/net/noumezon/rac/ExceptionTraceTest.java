package net.noumezon.rac;

import java.util.ArrayList;
import java.util.List;

final class ExceptionTraceTest {
    private ExceptionTraceTest() {}

    static void testKeepsOneLinePerDroppedError() {
        final List<String> out = new ArrayList<String>();
        ExceptionTrace trace = new ExceptionTrace(new Log() {
            @Override
            public void line(String line) {
                out.add(line);
            }
        });
        String[] input = {
            "Exception <a 'java/lang/ClassNotFoundException': com/avocent/Foo> (0x00000006c005f1b0)",
            " thrown in interpreter method <{method} {0x0000000108c002e8} 'findClass' in 'java/net/URLClassLoader'>",
            " at bci 44 for thread 0x000000012580d800",
            "Exception <a 'java/lang/ClassNotFoundException'> (0x00000006c02bf588) thrown in compiled method"
                    + " <{method} {0x000000010b814a08} 'loadClass'> at PC 0x000000010d3268c0 for thread 0x0000000132814800",
            "Thread 0x0000000132814800 continuing at PC 0x000000010d327d3c for exception thrown at PC 0x000000010d3268c0",
            "11/28/2026 09:51:13:052: Starting client.",
            "Exception <a 'java/io/IOException': Socket error while reading APCP response.> (0x00000006c5c18e78) ",
            "thrown [/zulu-src.git/hotspot/src/share/vm/prims/jni.cpp, line 712]",
            "for thread 0x000000012580d800",
            "Exception <a 'java/io/IOException': Socket error while reading APCP response.> (0x00000006c5c18e78)",
            " thrown in interpreter method <{method} {0x0000000108c002e8} 'a' in 'com/avocent/kvm/b/k'>",
            "Exception <a 'java/net/ConnectException'> (0x00000006c5c19000)",
            "Exception <a 'java/io/IOException': Socket error while reading APCP response.> (0x00000006c5c19100)"
                    + " thrown in compiled method <{method} {0x000000010b814a08} 'a'> at PC 0x000000010d3268c0",
            "11/28/2026 09:51:13:676:  Connection failed.",
        };
        for (String line : input) {
            trace.line(line);
        }
        Check.equal("[11/28/2026 09:51:13:052: Starting client., "
                + "vasistas: exception java.io.IOException: Socket error while reading APCP response., "
                + "vasistas: exception java.net.ConnectException, "
                + "11/28/2026 09:51:13:676:  Connection failed.]", out.toString());
    }

    static void testReadsNewerJavasExceptionLog() {
        final List<String> out = new ArrayList<String>();
        ExceptionTrace trace = new ExceptionTrace(new Log() {
            @Override
            public void line(String line) {
                out.add(line);
            }
        });
        String[] input = {
            "Exception <a 'java/lang/NoSuchMethodError'{0x0000000c9d03a518}: 'void java.lang.invoke.DirectMethodHandle"
                    + "$Holder.invokeStatic(java.lang.Object, java.lang.Object)'> (0x0000000c9d03a518) ",
            "thrown [src/hotspot/share/interpreter/linkResolver.cpp, line 804]",
            "for thread 0x0000000102cfff50",
            "Exception <a 'java/net/ConnectException'{0x0000000c9d04bc38}> (0x0000000c9d04bc38) ",
            "thrown [src/hotspot/share/prims/jni.cpp, line 511]",
            "Exception <a 'java/net/ConnectException'{0x0000000c9d04bc38}: Connection refused>",
            " thrown in interpreter method <{method} {0x000000013a041fd8} 'connect0' '(ZLjava/io/FileDescriptor;"
                    + "Ljava/net/InetAddress;I)I' in 'sun/nio/ch/Net'>",
            " at bci 0 for thread 0x0000000102cfff50 (main)",
            "Found catch-all handler for exception of type \"java.net.ConnectException\" in method \"connect\" at BCI: 248",
            "Exception <a 'java/net/ConnectException'{0x0000000c9d04bc38}: Connection refused>",
            "Found matching handler for exception of type \"java.net.ConnectException\" in method \"connect\" at BCI: 282",
            "Exception <a 'java/io/IOException'{0x0000000c9d04bd00}: a > b>",
            "11/29/2026 01:20:00:000:  Connection failed.",
        };
        for (String line : input) {
            trace.line(line);
        }
        Check.equal("[vasistas: exception java.net.ConnectException, "
                + "vasistas: exception java.net.ConnectException: Connection refused, "
                + "vasistas: exception java.io.IOException: a > b, "
                + "11/29/2026 01:20:00:000:  Connection failed.]", out.toString());
    }
}
