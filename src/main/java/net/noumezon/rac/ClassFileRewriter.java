package net.noumezon.rac;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Map;

/** Renames class references in the constant pool of a compiled class. */
final class ClassFileRewriter {
    private ClassFileRewriter() {}

    /**
     * Points every reference to a key of {@code renames} (internal names such
     * as {@code com/avocent/vm/avmLinuxLibrary}) at its value instead. Returns
     * the input array itself when nothing matched.
     */
    static byte[] rename(byte[] classFile, Map<String, String> renames) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(classFile));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(classFile.length + 256);
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeInt(in.readInt());
        out.writeShort(in.readUnsignedShort());
        out.writeShort(in.readUnsignedShort());
        int count = in.readUnsignedShort();
        out.writeShort(count);
        boolean changed = false;
        for (int i = 1; i < count; i++) {
            int tag = in.readUnsignedByte();
            out.writeByte(tag);
            switch (tag) {
                case 1:
                    String value = in.readUTF();
                    String renamed = renameUtf8(value, renames);
                    changed |= !renamed.equals(value);
                    out.writeUTF(renamed);
                    break;
                case 5: case 6:
                    copy(in, out, 8);
                    i++;
                    break;
                case 3: case 4: case 9: case 10: case 11: case 12: case 17: case 18:
                    copy(in, out, 4);
                    break;
                case 15:
                    copy(in, out, 3);
                    break;
                case 7: case 8: case 16: case 19: case 20:
                    copy(in, out, 2);
                    break;
                default:
                    throw new IOException("Unknown constant pool tag " + tag);
            }
        }
        if (!changed) {
            return classFile;
        }
        byte[] buffer = new byte[8192];
        for (int n; (n = in.read(buffer)) > 0; ) {
            out.write(buffer, 0, n);
        }
        out.flush();
        return bytes.toByteArray();
    }

    private static String renameUtf8(String value, Map<String, String> renames) {
        String exact = renames.get(value);
        if (exact != null) {
            return exact;
        }
        String result = value;
        for (Map.Entry<String, String> e : renames.entrySet()) {
            result = result.replace("L" + e.getKey() + ";", "L" + e.getValue() + ";");
        }
        return result;
    }

    private static void copy(DataInputStream in, DataOutputStream out, int n) throws IOException {
        for (int i = 0; i < n; i++) {
            out.writeByte(in.readUnsignedByte());
        }
    }
}
