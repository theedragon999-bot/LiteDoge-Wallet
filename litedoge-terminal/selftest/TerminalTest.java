import info.litedoge.terminal.ShellSession;
import info.litedoge.terminal.TarExtractor;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.util.Arrays;
import java.util.Locale;
import java.util.zip.GZIPOutputStream;

/**
 * Tests the pure-Java archive path used by the terminal tab. Run:
 *
 * javac --release 8 -d build-terminal-test selftest/TerminalTest.java \
 *   java/info/litedoge/wallet/terminal/{TarExtractor,ShellSession}.java
 * java -cp build-terminal-test TerminalTest
 */
public final class TerminalTest {

    private static int passed;
    private static int failed;
    private static final Charset UTF8 = Charset.forName("UTF-8");

    public static void main(String[] args) throws Exception {
        File root = File.createTempFile("litedoge-terminal-test", "");
        if (!root.delete() || !root.mkdirs()) {
            throw new IOException("cannot create temp dir");
        }

        testBasic(root);
        testGzip(root);
        testTraversal(root);
        testSymlink(root);

        check("archive name detection", TarExtractor.isArchive(new File("a.tar"))
                && TarExtractor.isArchive(new File("a.tar.gz"))
                && TarExtractor.isArchive(new File("a.tgz"))
                && !TarExtractor.isArchive(new File("a.txt")));
        check("shell quoting", "'a b'".equals(ShellSession.quote("a b"))
                && "'it'\\''s'".equals(ShellSession.quote("it's"))
                && "plain.txt".equals(ShellSession.quote("plain.txt")));

        System.out.println();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed != 0) {
            System.exit(1);
        }
    }

    private static void testBasic(File root) throws Exception {
        byte[] archive = tar(false,
                entry("folder/", '5', new byte[0], null),
                entry("folder/a.txt", '0', "hello".getBytes(UTF8), null),
                entry("b.txt", '0', "world".getBytes(UTF8), null));
        File dest = new File(root, "basic");
        TarExtractor.Result result = TarExtractor.extract(new ByteArrayInputStream(archive), dest);
        check("basic tar files", result.files == 2);
        check("basic tar directories", result.directories == 1);
        check("basic tar no skipped", result.skipped == 0);
        check("basic tar content", "hello".equals(read(new File(dest, "folder/a.txt")))
                && "world".equals(read(new File(dest, "b.txt"))));
    }

    private static void testGzip(File root) throws Exception {
        byte[] plain = tar(false,
                entry("gzip.txt", '0', "compressed".getBytes(UTF8), null));
        ByteArrayOutputStream gz = new ByteArrayOutputStream();
        GZIPOutputStream out = new GZIPOutputStream(gz);
        out.write(plain);
        out.close();
        File archive = new File(root, "sample.tar.gz");
        FileOutputStream file = new FileOutputStream(archive);
        file.write(gz.toByteArray());
        file.close();
        File dest = new File(root, "gzip");
        TarExtractor.Result result = TarExtractor.extract(archive, dest);
        check("gzip tar files", result.files == 1);
        check("gzip tar content", "compressed".equals(read(new File(dest, "gzip.txt"))));
    }

    private static void testTraversal(File root) throws Exception {
        byte[] archive = tar(false,
                entry("../escape.txt", '0', "no".getBytes(UTF8), null));
        File dest = new File(root, "traversal");
        boolean rejected = false;
        try {
            TarExtractor.extract(new ByteArrayInputStream(archive), dest);
        } catch (IOException expected) {
            rejected = true;
        }
        check("traversal rejected", rejected);
        check("traversal did not write outside", !new File(root, "escape.txt").exists());
    }

    private static void testSymlink(File root) throws Exception {
        byte[] archive = tar(false,
                entry("link", '2', new byte[0], "/etc/passwd"));
        File dest = new File(root, "symlink");
        TarExtractor.Result result = TarExtractor.extract(new ByteArrayInputStream(archive), dest);
        check("symlink skipped", result.skipped == 1);
        check("symlink not materialised", !new File(dest, "link").exists());
    }

    private static Entry entry(String name, char type, byte[] data, String link) {
        return new Entry(name, type, data, link);
    }

    private static final class Entry {
        final String name;
        final char type;
        final byte[] data;
        final String link;

        Entry(String name, char type, byte[] data, String link) {
            this.name = name;
            this.type = type;
            this.data = data;
            this.link = link;
        }
    }

    private static byte[] tar(boolean gzip, Entry... entries) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (Entry entry : entries) {
            byte[] header = new byte[512];
            put(header, 0, 100, entry.name);
            put(header, 100, 8, "0000644");
            put(header, 108, 8, "0000000");
            put(header, 116, 8, "0000000");
            put(header, 124, 12, String.format(Locale.US, "%011o", entry.data.length));
            put(header, 136, 12, "00000000000");
            for (int i = 148; i < 156; i++) {
                header[i] = ' ';
            }
            header[156] = (byte) entry.type;
            if (entry.link != null) {
                put(header, 157, 100, entry.link);
            }
            put(header, 257, 6, "ustar");
            header[262] = 0;
            put(header, 263, 2, "00");
            int checksum = 0;
            for (byte b : header) {
                checksum += b & 0xFF;
            }
            put(header, 148, 8, String.format(Locale.US, "%06o", checksum));
            header[154] = 0;
            header[155] = ' ';
            out.write(header);
            out.write(entry.data);
            int padding = (512 - (entry.data.length % 512)) % 512;
            out.write(new byte[padding]);
        }
        out.write(new byte[1024]);
        byte[] plain = out.toByteArray();
        if (!gzip) {
            return plain;
        }
        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        GZIPOutputStream gz = new GZIPOutputStream(compressed);
        gz.write(plain);
        gz.close();
        return compressed.toByteArray();
    }

    private static void put(byte[] target, int offset, int length, String value) {
        byte[] bytes = value.getBytes(UTF8);
        System.arraycopy(bytes, 0, target, offset, Math.min(length, bytes.length));
    }

    private static String read(File file) throws IOException {
        InputStream in = new FileInputStream(file);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[1024];
            int n;
            while ((n = in.read(buffer)) > 0) {
                out.write(buffer, 0, n);
            }
            return new String(out.toByteArray(), UTF8);
        } finally {
            in.close();
        }
    }

    private static void check(String name, boolean condition) {
        if (condition) {
            passed++;
            System.out.println("  ok   " + name);
        } else {
            failed++;
            System.out.println("  FAIL " + name);
        }
    }
}
