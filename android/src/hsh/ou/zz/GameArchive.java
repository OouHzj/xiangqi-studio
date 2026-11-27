package hsh.ou.zz;

import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FilterReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.RandomAccessFile;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Stream the local chess library through same-directory staging files. */
final class GameArchive {
    private static final long RECORD_LIMIT = 16L * 1024 * 1024;
    private static final long ARCHIVE_LIMIT = 128L * 1024 * 1024;
    private static final int ENTRY_LIMIT = 1000;

    private GameArchive() {}

    static synchronized File save(File dir, String name, String text) throws IOException {
        File pending = File.createTempFile(".record-", ".tmp", dir);
        try {
            writeRecord(pending, text);
            return publish(dir, name, pending);
        } finally {
            pending.delete();
        }
    }

    static synchronized File backup(File dir, String name, List<File> games) throws IOException {
        if (games.size() > ENTRY_LIMIT) throw new IOException("备份最多支持 1000 份棋谱");
        File pending = File.createTempFile(".backup-", ".tmp", dir);
        try {
            try (FileOutputStream file = new FileOutputStream(pending);
                 ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(file))) {
                long left = ARCHIVE_LIMIT;
                for (File game : games) {
                    if (!validName(game.getName())) throw new IOException("无法备份 " + game.getName());
                    zip.putNextEntry(new ZipEntry(game.getName()));
                    try (InputStream in = new FileInputStream(game)) {
                        left -= copy(in, zip, Math.min(left, RECORD_LIMIT));
                    }
                    zip.closeEntry();
                }
                zip.finish();
                zip.flush();
                file.getFD().sync();
            }
            return publish(dir, name, pending);
        } finally {
            pending.delete();
        }
    }

    static synchronized int restore(File dir, File backup) throws IOException {
        List<Pending> staged = new ArrayList<>();
        List<File> published = new ArrayList<>();
        try {
            if (backup.getName().endsWith(".zip")) readZip(dir, backup, staged);
            else readLegacy(dir, backup, staged);
            for (Pending item : staged) published.add(publish(dir, item.name, item.file));
            return published.size();
        } catch (IOException error) {
            for (File file : published) {
                if (!file.delete()) error.addSuppressed(new IOException("无法撤回 " + file.getName()));
            }
            throw error;
        } finally {
            for (Pending item : staged) item.file.delete();
        }
    }

    private static void readZip(File dir, File backup, List<Pending> staged) throws IOException {
        if (backup.length() > ARCHIVE_LIMIT + 1024 * 1024) throw new IOException("备份文件过大");
        long left = ARCHIVE_LIMIT;
        // Reading through ZipFile also verifies that the archive has a central directory.
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(backup)) {
            if (zip.size() > ENTRY_LIMIT) throw new IOException("备份包含过多棋谱");
            java.util.Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();
                if (!validName(name) || entry.isDirectory()) throw new IOException("备份含无效棋谱名");
                Pending item = stage(dir, name, staged);
                try (InputStream in = zip.getInputStream(entry);
                     FileOutputStream out = new FileOutputStream(item.file)) {
                    java.util.zip.CRC32 crc = new java.util.zip.CRC32();
                    long copied = copy(new java.util.zip.CheckedInputStream(in, crc), out, Math.min(left, RECORD_LIMIT));
                    if (copied != entry.getSize() || crc.getValue() != entry.getCrc()) {
                        throw new IOException("备份棋谱校验失败");
                    }
                    left -= copied;
                    out.getFD().sync();
                }
            }
        }
    }

    private static void readLegacy(File dir, File backup, List<Pending> staged) throws IOException {
        if (backup.length() > ARCHIVE_LIMIT) throw new IOException("备份文件过大");
        try (BufferedReader reader = new BufferedReader(new BoundedLegacyLines(new InputStreamReader(
                new FileInputStream(backup), StandardCharsets.UTF_8)))) {
            StringBuilder record = null;
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.startsWith("#fen|")) {
                    if (record != null) stageLegacy(dir, record, staged);
                    record = new StringBuilder();
                }
                if (record == null) continue;
                if (record.length() + (long) line.length() > RECORD_LIMIT) throw new IOException("棋谱超过 16 MiB");
                record.append(line).append('\n');
            }
            if (record != null) stageLegacy(dir, record, staged);
        }
    }

    private static void stageLegacy(File dir, StringBuilder record, List<Pending> staged) throws IOException {
        Pending item = stage(dir, "恢复-" + (staged.size() + 1) + ".hsh", staged);
        writeRecord(item.file, record.toString().trim());
    }

    private static void writeRecord(File file, String text) throws IOException {
        if (text.length() > RECORD_LIMIT) throw new IOException("棋谱超过 16 MiB");
        try (FileOutputStream out = new FileOutputStream(file);
             BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8))) {
            writer.write(text);
        }
        if (file.length() > RECORD_LIMIT) throw new IOException("棋谱超过 16 MiB");
        try (RandomAccessFile out = new RandomAccessFile(file, "rw")) {
            out.getFD().sync();
        }
    }

    /** Bound physical lines before BufferedReader assembles one into a String. */
    private static final class BoundedLegacyLines extends FilterReader {
        private int consecutiveChars;

        BoundedLegacyLines(Reader source) { super(source); }

        @Override public int read(char[] buffer, int offset, int length) throws IOException {
            int count = super.read(buffer, offset, length);
            for (int i = offset; i < offset + count; i++) {
                char next = buffer[i];
                if (next == '\n' || next == '\r') {
                    consecutiveChars = 0;
                } else if (++consecutiveChars > RECORD_LIMIT) {
                    throw new IOException("棋谱行超过 16 MiB");
                }
            }
            return count;
        }
    }

    private static Pending stage(File dir, String name, List<Pending> staged) throws IOException {
        if (staged.size() == ENTRY_LIMIT) throw new IOException("备份包含过多棋谱");
        Pending item = new Pending(name, File.createTempFile(".restore-", ".tmp", dir));
        staged.add(item);
        return item;
    }

    private static boolean validName(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        if (name.length() > 120 || (!lower.endsWith(".hsh") && !lower.endsWith(".pgn"))
                || name.startsWith(".")) return false;
        for (int i = 0; i < name.length(); i++) {
            char ch = name.charAt(i);
            if (ch < 0x20 || "/\\:*?\"<>|".indexOf(ch) >= 0) return false;
        }
        return true;
    }

    private static File publish(File dir, String name, File pending) throws IOException {
        int dot = name.lastIndexOf('.');
        String stem = name.substring(0, dot);
        String suffix = name.substring(dot);
        File target = new File(dir, name);
        for (int i = 2; target.exists(); i++) target = new File(dir, stem + "-" + i + suffix);
        if (!pending.renameTo(target)) throw new IOException("无法发布 " + target.getName());
        return target;
    }

    private static long copy(InputStream in, OutputStream out, long limit) throws IOException {
        byte[] buf = new byte[32 * 1024];
        long size = 0;
        int n;
        while ((n = in.read(buf)) != -1) {
            size += n;
            if (size > limit) throw new IOException("备份超过大小限制");
            out.write(buf, 0, n);
        }
        return size;
    }

    private static final class Pending {
        final String name;
        final File file;
        Pending(String name, File file) { this.name = name; this.file = file; }
    }
}
