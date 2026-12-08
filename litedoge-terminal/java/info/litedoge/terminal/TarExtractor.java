package info.litedoge.terminal;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PushbackInputStream;
import java.util.zip.GZIPInputStream;

/**
 * Extracts ordinary ustar archives without invoking a native tar binary.
 *
 * <p>This is deliberately smaller than GNU tar. It handles regular files and directories, gzip,
 * and GNU long names. Symlinks and hardlinks are skipped, and every path is checked against the
 * destination, so an archive cannot write outside the terminal workspace with {@code ../} or an
 * absolute path. That matters because archives are downloaded from anywhere.
 */
public final class TarExtractor {

    private static final int BLOCK = 512;
    private static final int MAX_ENTRIES = 4000;
    private static final long MAX_BYTES = 128L * 1024L * 1024L;

    private TarExtractor() {
    }

    public static final class Result {
        public final int files;
        public final int directories;
        public final int skipped;
        public final long bytes;

        Result(int files, int directories, int skipped, long bytes) {
            this.files = files;
            this.directories = directories;
            this.skipped = skipped;
            this.bytes = bytes;
        }

        public String summary() {
            StringBuilder s = new StringBuilder();
            s.append(files).append(files == 1 ? " file" : " files");
            if (directories > 0) {
                s.append(", ").append(directories)
                        .append(directories == 1 ? " directory" : " directories");
            }
            if (skipped > 0) {
                s.append(", ").append(skipped).append(" skipped");
            }
            s.append(" · ").append(size(bytes));
            return s.toString();
        }
    }

    public static boolean isArchive(File file) {
        String name = file == null ? "" : file.getName().toLowerCase(java.util.Locale.US);
        return name.endsWith(".tar") || name.endsWith(".tar.gz") || name.endsWith(".tgz");
    }

    public static Result extract(File archive, File destination) throws IOException {
        if (archive == null || !archive.isFile()) {
            throw new IOException("Archive not found.");
        }
        InputStream raw = new BufferedInputStream(new FileInputStream(archive));
        try {
            return extract(raw, destination);
        } finally {
            raw.close();
        }
    }

    public static Result extract(InputStream raw, File destination) throws IOException {
        if (raw == null) {
            throw new IOException("Empty archive.");
        }
        InputStream input = maybeGzip(raw);
        File dest = destination.getCanonicalFile();
        if (!dest.exists() && !dest.mkdirs()) {
            throw new IOException("Cannot create " + dest.getAbsolutePath());
        }
        String base = dest.getPath();
        String basePrefix = base.endsWith(File.separator) ? base : base + File.separator;

        byte[] header = new byte[BLOCK];
        int files = 0;
        int directories = 0;
        int skipped = 0;
        long bytes = 0;
        int entries = 0;
        String pendingName = null;

        while (true) {
            int got = readBlock(input, header);
            if (got == 0) {
                break;
            }
            if (got != BLOCK) {
                throw new IOException("Truncated tar header.");
            }
            if (isZero(header)) {
                break;
            }
            if (++entries > MAX_ENTRIES) {
                throw new IOException("Archive has too many entries.");
            }
            long storedChecksum = octal(header, 148, 8);
            if (storedChecksum != checksum(header)) {
                throw new IOException("Bad tar header checksum.");
            }

            String name = field(header, 0, 100);
            String prefix = field(header, 345, 155);
            if (prefix.length() > 0) {
                name = prefix + "/" + name;
            }
            if (pendingName != null) {
                name = pendingName;
                pendingName = null;
            }
            char type = (char) (header[156] & 0xFF);
            long size = octal(header, 124, 12);
            if (size < 0 || size > MAX_BYTES) {
                throw new IOException("Tar entry is too large.");
            }

            if (type == 'L') {
                pendingName = readName(input, size);
                continue;
            }
            if (type == 'x' || type == 'g' || type == 'K') {
                skip(input, size);
                continue;
            }

            String clean = safeName(name);
            File target = clean.length() == 0 ? dest : new File(dest, clean).getCanonicalFile();
            if (!target.getPath().equals(base) && !target.getPath().startsWith(basePrefix)) {
                throw new IOException("Archive path escapes the workspace: " + name);
            }

            if (type == '5') {
                if (!target.exists() && !target.mkdirs()) {
                    throw new IOException("Cannot create directory " + target.getAbsolutePath());
                }
                if (!target.isDirectory()) {
                    throw new IOException("Not a directory: " + target.getAbsolutePath());
                }
                directories++;
                skip(input, size);
                continue;
            }

            if (type == '0' || type == 0) {
                if (bytes + size > MAX_BYTES) {
                    throw new IOException("Archive expands past " + size(MAX_BYTES) + ".");
                }
                File parent = target.getParentFile();
                if (parent != null && !parent.exists() && !parent.mkdirs()) {
                    throw new IOException("Cannot create " + parent.getAbsolutePath());
                }
                if (target.isDirectory()) {
                    throw new IOException("File replaces a directory: " + target.getAbsolutePath());
                }
                FileOutputStream out = new FileOutputStream(target);
                try {
                    copy(input, out, size);
                } finally {
                    out.close();
                }
                bytes += size;
                files++;
                int mode = (int) octal(header, 100, 8);
                if ((mode & 0100) != 0) {
                    // Best effort: scripts still run as "sh file" even when this is refused.
                    target.setExecutable(true, true);
                }
                continue;
            }

            // Symlinks, hardlinks, devices and unknown types are not materialised.
            skipped++;
            skip(input, size);
        }

        return new Result(files, directories, skipped, bytes);
    }

    private static InputStream maybeGzip(InputStream raw) throws IOException {
        PushbackInputStream probe = new PushbackInputStream(raw, 2);
        int a = probe.read();
        int b = probe.read();
        if (b >= 0) {
            probe.unread(b);
        }
        if (a >= 0) {
            probe.unread(a);
        }
        if (a == 0x1F && b == 0x8B) {
            return new GZIPInputStream(probe);
        }
        return probe;
    }

    private static int readBlock(InputStream in, byte[] header) throws IOException {
        int read = 0;
        while (read < BLOCK) {
            int n = in.read(header, read, BLOCK - read);
            if (n < 0) {
                break;
            }
            read += n;
        }
        return read;
    }

    private static boolean isZero(byte[] block) {
        for (byte b : block) {
            if (b != 0) {
                return false;
            }
        }
        return true;
    }

    private static long checksum(byte[] header) {
        long sum = 0;
        for (int i = 0; i < BLOCK; i++) {
            sum += (i >= 148 && i < 156) ? ' ' : (header[i] & 0xFF);
        }
        return sum;
    }

    private static String field(byte[] header, int offset, int length) {
        int end = offset;
        while (end < offset + length && header[end] != 0) {
            end++;
        }
        return new String(header, offset, end - offset, java.nio.charset.Charset.forName("UTF-8"))
                .trim();
    }

    private static long octal(byte[] header, int offset, int length) throws IOException {
        int i = offset;
        int end = offset + length;
        while (i < end && (header[i] == ' ' || header[i] == 0)) {
            i++;
        }
        if (i < end && (header[i] & 0x80) != 0) {
            throw new IOException("Base-256 tar numbers are not supported.");
        }
        long value = 0;
        boolean saw = false;
        while (i < end && header[i] != 0 && header[i] != ' ') {
            int c = header[i] & 0xFF;
            if (c < '0' || c > '7') {
                throw new IOException("Bad tar number.");
            }
            value = (value << 3) + (c - '0');
            saw = true;
            i++;
        }
        return saw ? value : 0;
    }

    private static String readName(InputStream in, long size) throws IOException {
        if (size < 0 || size > 4096) {
            skip(in, size);
            return null;
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream((int) size);
        copy(in, out, size);
        return new String(out.toByteArray(), java.nio.charset.Charset.forName("UTF-8")).trim();
    }

    private static String safeName(String raw) throws IOException {
        String name = raw == null ? "" : raw.replace('\\', '/');
        while (name.startsWith("./")) {
            name = name.substring(2);
        }
        if (name.startsWith("/") || name.matches("^[A-Za-z]:.*")) {
            throw new IOException("Absolute archive path: " + raw);
        }
        StringBuilder clean = new StringBuilder();
        String[] parts = name.split("/");
        for (String part : parts) {
            if (part.length() == 0 || ".".equals(part)) {
                continue;
            }
            if ("..".equals(part)) {
                throw new IOException("Archive path escapes the workspace: " + raw);
            }
            if (clean.length() > 0) {
                clean.append('/');
            }
            clean.append(part);
        }
        return clean.toString();
    }

    private static void copy(InputStream in, java.io.OutputStream out, long size)
            throws IOException {
        byte[] buffer = new byte[8192];
        long left = size;
        while (left > 0) {
            int want = (int) Math.min(buffer.length, left);
            int n = in.read(buffer, 0, want);
            if (n < 0) {
                throw new IOException("Truncated tar data.");
            }
            out.write(buffer, 0, n);
            left -= n;
        }
        skipPadding(in, size);
    }

    private static void skip(InputStream in, long size) throws IOException {
        long left = size;
        while (left > 0) {
            long n = in.skip(left);
            if (n <= 0) {
                if (in.read() < 0) {
                    throw new IOException("Truncated tar data.");
                }
                n = 1;
            }
            left -= n;
        }
        skipPadding(in, size);
    }

    private static void skipPadding(InputStream in, long size) throws IOException {
        long padding = (BLOCK - (size % BLOCK)) % BLOCK;
        while (padding > 0) {
            long n = in.skip(padding);
            if (n <= 0) {
                if (in.read() < 0) {
                    throw new IOException("Truncated tar padding.");
                }
                n = 1;
            }
            padding -= n;
        }
    }

    private static String size(long bytes) {
        if (bytes >= 1024L * 1024L) {
            return String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
        }
        if (bytes >= 1024L) {
            return String.format(java.util.Locale.US, "%.1f KB", bytes / 1024.0);
        }
        return bytes + " B";
    }
}
