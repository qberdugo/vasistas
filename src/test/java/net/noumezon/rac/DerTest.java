package net.noumezon.rac;

import java.io.IOException;
import java.util.Calendar;
import java.util.TimeZone;

final class DerTest {
    private DerTest() {}

    static void testObjectIdentifiersRoundTrip() throws Exception {
        for (String oid : new String[] {"1.2.840.113549.1.1.11", "2.5.29.17", "1.3.6.1.5.5.7.3.1", "2.999.3"}) {
            Check.equal(oid, Der.parse(Der.oid(oid)).oid());
        }
        Check.equal(new byte[] {0x06, 0x03, 0x55, 0x1D, 0x11}, Der.oid("2.5.29.17"));
    }

    static void testNamedBitsDropTrailingZeros() {
        Check.equal(new byte[] {0x03, 0x02, 0x05, (byte) 0xA0}, Der.namedBits(0, 2));
        Check.equal(new byte[] {0x03, 0x02, 0x01, 0x06}, Der.namedBits(5, 6));
        Check.equal(new byte[] {0x03, 0x03, 0x07, 0x00, (byte) 0x80}, Der.namedBits(8));
    }

    static void testLongLengths() throws Exception {
        byte[] encoded = Der.octetString(new byte[300]);
        Check.equal(new byte[] {0x04, (byte) 0x82, 0x01, 0x2C}, java.util.Arrays.copyOf(encoded, 4));
        Check.equal(300, Der.parse(encoded).content().length);
    }

    static void testTimesSwitchToGeneralizedTimeIn2050() {
        Calendar calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        calendar.clear();
        calendar.set(2049, Calendar.DECEMBER, 31, 23, 59, 59);
        Check.equal("491231235959Z", new String(java.util.Arrays.copyOfRange(Der.time(calendar.getTime()), 2, 15)));
        Check.equal(Der.UTC_TIME, (int) Der.time(calendar.getTime())[0]);
        calendar.set(2050, Calendar.JANUARY, 1, 0, 0, 0);
        Check.equal(Der.GENERALIZED_TIME, (int) Der.time(calendar.getTime())[0]);
    }

    static void testRejectsTruncatedData() {
        Check.fails(IOException.class, new Check.Action() {
            @Override
            public void run() throws Exception {
                Der.parse(new byte[] {0x30, 0x05, 0x02, 0x01});
            }
        });
        Check.fails(IOException.class, new Check.Action() {
            @Override
            public void run() throws Exception {
                Der.parse(new byte[] {0x30, (byte) 0x85, 1, 1, 1, 1, 1});
            }
        });
    }
}
