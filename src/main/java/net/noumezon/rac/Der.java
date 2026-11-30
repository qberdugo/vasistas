package net.noumezon.rac;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.Charset;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** The few DER (ASN.1) encodings needed to read certificate requests and to write certificates. */
final class Der {
    static final int BOOLEAN = 0x01;
    static final int INTEGER = 0x02;
    static final int BIT_STRING = 0x03;
    static final int OCTET_STRING = 0x04;
    static final int NULL = 0x05;
    static final int OID = 0x06;
    static final int UTF8_STRING = 0x0C;
    static final int IA5_STRING = 0x16;
    static final int UTC_TIME = 0x17;
    static final int GENERALIZED_TIME = 0x18;
    static final int SEQUENCE = 0x30;
    static final int SET = 0x31;

    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final Charset ASCII = Charset.forName("US-ASCII");

    private Der() {}

    static byte[] encode(int tag, byte[] content) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(content.length + 6);
        out.write(tag);
        int length = content.length;
        if (length < 0x80) {
            out.write(length);
        } else {
            int bytes = length > 0xFFFFFF ? 4 : length > 0xFFFF ? 3 : length > 0xFF ? 2 : 1;
            out.write(0x80 | bytes);
            for (int i = bytes - 1; i >= 0; i--) {
                out.write(length >>> (8 * i));
            }
        }
        out.write(content, 0, content.length);
        return out.toByteArray();
    }

    static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            out.write(part, 0, part.length);
        }
        return out.toByteArray();
    }

    static byte[] sequence(byte[]... elements) {
        return encode(SEQUENCE, concat(elements));
    }

    /** A SET of one element, or of elements already in DER order. */
    static byte[] set(byte[]... elements) {
        return encode(SET, concat(elements));
    }

    static byte[] integer(BigInteger value) {
        return encode(INTEGER, value.toByteArray());
    }

    static byte[] integer(long value) {
        return integer(BigInteger.valueOf(value));
    }

    static byte[] bool(boolean value) {
        return encode(BOOLEAN, new byte[] {value ? (byte) 0xFF : 0});
    }

    static byte[] nul() {
        return new byte[] {NULL, 0};
    }

    static byte[] octetString(byte[] value) {
        return encode(OCTET_STRING, value);
    }

    static byte[] bitString(byte[] value) {
        byte[] content = new byte[value.length + 1];
        System.arraycopy(value, 0, content, 1, value.length);
        return encode(BIT_STRING, content);
    }

    /** A named-bit BIT STRING such as a key usage: bit 0 is the most significant bit of the first byte. */
    static byte[] namedBits(int... bits) {
        int highest = -1;
        for (int bit : bits) {
            highest = Math.max(highest, bit);
        }
        if (highest < 0) {
            return encode(BIT_STRING, new byte[] {0});
        }
        byte[] content = new byte[1 + highest / 8 + 1];
        for (int bit : bits) {
            content[1 + bit / 8] |= (byte) (0x80 >>> (bit % 8));
        }
        content[0] = (byte) (7 - highest % 8);
        return encode(BIT_STRING, content);
    }

    static byte[] oid(String dotted) {
        String[] arcs = dotted.split("\\.");
        if (arcs.length < 2) {
            throw new IllegalArgumentException("Bad object identifier " + dotted);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeArc(out, Long.parseLong(arcs[0]) * 40 + Long.parseLong(arcs[1]));
        for (int i = 2; i < arcs.length; i++) {
            writeArc(out, Long.parseLong(arcs[i]));
        }
        return encode(OID, out.toByteArray());
    }

    private static void writeArc(ByteArrayOutputStream out, long value) {
        int groups = 1;
        while (groups < 10 && (value >>> (7 * groups)) != 0) {
            groups++;
        }
        for (int i = groups - 1; i >= 0; i--) {
            int b = (int) ((value >>> (7 * i)) & 0x7F);
            out.write(i == 0 ? b : b | 0x80);
        }
    }

    static byte[] utf8(String text) {
        return encode(UTF8_STRING, text.getBytes(UTF8));
    }

    static byte[] ia5(String text) {
        return encode(IA5_STRING, text.getBytes(ASCII));
    }

    /** UTCTime up to 2049, GeneralizedTime after, as RFC 5280 requires. */
    static byte[] time(Date date) {
        Calendar calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.ROOT);
        calendar.setTime(date);
        int year = calendar.get(Calendar.YEAR);
        boolean utc = year >= 1950 && year < 2050;
        SimpleDateFormat format = new SimpleDateFormat(utc ? "yyMMddHHmmss'Z'" : "yyyyMMddHHmmss'Z'", Locale.ROOT);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        return encode(utc ? UTC_TIME : GENERALIZED_TIME, format.format(date).getBytes(ASCII));
    }

    /** {@code [number] EXPLICIT}: a constructed context tag around one encoded element. */
    static byte[] explicit(int number, byte[] element) {
        return encode(0xA0 | number, element);
    }

    /** {@code [number] IMPLICIT} for a primitive value: the context tag replaces the value's own. */
    static byte[] implicit(int number, byte[] content) {
        return encode(0x80 | number, content);
    }

    /** One element of DER data, with its position in the bytes it was read from. */
    static final class Element {
        final int tag;
        private final byte[] data;
        private final int start;
        private final int contentStart;
        private final int end;

        Element(byte[] data, int tag, int start, int contentStart, int end) {
            this.data = data;
            this.tag = tag;
            this.start = start;
            this.contentStart = contentStart;
            this.end = end;
        }

        byte[] content() {
            return Arrays.copyOfRange(data, contentStart, end);
        }

        /** The element with its tag and length, as it appeared. */
        byte[] encoded() {
            return Arrays.copyOfRange(data, start, end);
        }

        Element expect(int expected) throws IOException {
            if (tag != expected) {
                throw new IOException(String.format("Expected DER tag 0x%02X, found 0x%02X", expected, tag));
            }
            return this;
        }

        List<Element> children() throws IOException {
            if ((tag & 0x20) == 0) {
                throw new IOException(String.format("DER tag 0x%02X has no children", tag));
            }
            return read(data, contentStart, end);
        }

        Element child(int index) throws IOException {
            List<Element> children = children();
            if (index >= children.size()) {
                throw new IOException("A DER element is missing a part");
            }
            return children.get(index);
        }

        BigInteger integer() throws IOException {
            expect(INTEGER);
            if (end == contentStart) {
                throw new IOException("Empty DER integer");
            }
            return new BigInteger(content());
        }

        /** The bytes of a BIT STRING that has no unused bits, such as a key or a signature. */
        byte[] bits() throws IOException {
            expect(BIT_STRING);
            if (end == contentStart || data[contentStart] != 0) {
                throw new IOException("Unexpected DER bit string");
            }
            return Arrays.copyOfRange(data, contentStart + 1, end);
        }

        String oid() throws IOException {
            expect(OID);
            StringBuilder dotted = new StringBuilder();
            long value = 0;
            boolean first = true;
            for (int i = contentStart; i < end; i++) {
                if (value > (Long.MAX_VALUE >>> 7)) {
                    throw new IOException("DER object identifier too long");
                }
                value = (value << 7) | (data[i] & 0x7F);
                if ((data[i] & 0x80) == 0) {
                    if (first) {
                        int top = value < 40 ? 0 : value < 80 ? 1 : 2;
                        dotted.append(top).append('.').append(value - 40L * top);
                        first = false;
                    } else {
                        dotted.append('.').append(value);
                    }
                    value = 0;
                } else if (i == end - 1) {
                    throw new IOException("Truncated DER object identifier");
                }
            }
            if (first) {
                throw new IOException("Empty DER object identifier");
            }
            return dotted.toString();
        }
    }

    /** Reads exactly one element filling {@code data}. */
    static Element parse(byte[] data) throws IOException {
        List<Element> elements = read(data, 0, data.length);
        if (elements.size() != 1) {
            throw new IOException("Not a single DER element");
        }
        return elements.get(0);
    }

    static List<Element> read(byte[] data, int from, int to) throws IOException {
        List<Element> elements = new ArrayList<Element>();
        int i = from;
        while (i < to) {
            int start = i;
            int tag = data[i++] & 0xFF;
            if ((tag & 0x1F) == 0x1F) {
                throw new IOException("Unsupported DER tag");
            }
            if (i >= to) {
                throw new IOException("Truncated DER data");
            }
            int first = data[i++] & 0xFF;
            long length;
            if (first < 0x80) {
                length = first;
            } else {
                int bytes = first & 0x7F;
                if (bytes == 0 || bytes > 4 || i + bytes > to) {
                    throw new IOException("Unsupported DER length");
                }
                length = 0;
                for (int k = 0; k < bytes; k++) {
                    length = (length << 8) | (data[i++] & 0xFF);
                }
            }
            if (length > to - i) {
                throw new IOException("Truncated DER data");
            }
            elements.add(new Element(data, tag, start, i, i + (int) length));
            i += (int) length;
        }
        return elements;
    }
}
