package app.liteflix.tv.data;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.HttpsURLConnection;

import app.liteflix.tv.data.CatalogRepository.Document;

/** Fixed public downloads and one app-private, crash-resistant file per document. */
final class CatalogStore {
    private static final int MAGIC = 0x4c465431; // LFT1; bump when changing wire or file format.
    private static final int HEADER_SIZE = 4 + 4 + 8 + 4;
    private static final int HASH_SIZE = 32;
    private static final String GH_PROXY = "https://gh-proxy.com/";
    private static final String GH_PROXY_NET = "https://ghproxy.net/";
    private static final String JSDELIVR = "https://fastly.jsdelivr.net/gh/Enoseboy/liteflix-catalog@main/";
    private final File dir;
    CatalogStore(File dir) { this.dir = dir; }

    /** Fixed public data paths only, in fallback order. Redirects and other hosts stay forbidden. */
    static List<String> candidates(Document doc) {
        String raw = doc.endpoint();
        return List.of(raw, GH_PROXY + raw, GH_PROXY_NET + raw, JSDELIVR + doc.key() + ".json");
    }

    interface Opener { HttpsURLConnection open(String url) throws IOException; }

    static byte[] download(Document doc) throws IOException {
        return download(doc, url -> (HttpsURLConnection) new URL(url).openConnection());
    }

    static byte[] download(Document doc, Opener opener) throws IOException {
        IOException failure = null;
        for (String url : candidates(doc)) {
            try {
                return download(doc, opener.open(url));
            } catch (IOException failed) {
                failure = failed;
            }
        }
        throw failure != null ? failure : new IOException("network");
    }

    static byte[] download(Document doc, HttpsURLConnection connection) throws IOException {
        if (!candidates(doc).contains(connection.getURL().toExternalForm())) {
            connection.disconnect();
            throw new IOException("origin");
        }
        connection.setUseCaches(false);
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(6000);
        connection.setRequestProperty("Accept", "application/json, text/plain");
        connection.setRequestProperty("Accept-Encoding", "identity");
        try {
            long start = System.nanoTime();
            if (connection.getResponseCode() != 200) throw new IOException("http");
            int n = connection.getContentLength();
            if (n > doc.maxBytes || n == 0) throw new IOException("length");
            String encoding = connection.getContentEncoding();
            if (encoding != null && !"identity".equalsIgnoreCase(encoding)) throw new IOException("encoding");
            try (InputStream in = connection.getInputStream()) {
                return boundedRead(in, n, doc.maxBytes, start);
            }
        } finally {
            connection.disconnect();
        }
    }

    static byte[] boundedRead(InputStream in, int expected, int max, long start) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(8192);
        byte[] chunk = new byte[8192];
        int n;
        while ((n = in.read(chunk)) != -1) {
            if (Thread.currentThread().isInterrupted() ||
                    System.nanoTime() - start >= TimeUnit.SECONDS.toNanos(15))
                throw new SocketTimeoutException("budget");
            if (n > max - out.size()) throw new IOException("size");
            out.write(chunk, 0, n);
        }
        if (out.size() == 0 || (expected >= 0 && out.size() != expected)) throw new IOException("partial");
        return out.toByteArray();
    }

    static final class Record {
        final long savedAt;
        final byte[] bytes;
        Record(long savedAt, byte[] bytes) { this.savedAt = savedAt; this.bytes = bytes; }
    }
    private File path(Document doc) { return new File(dir, doc.key() + ".v1.cache"); }

    Record read(Document doc) throws IOException {
        File file = path(doc);
        if (!file.isFile()) return null;
        try (DataInputStream in = new DataInputStream(new FileInputStream(file))) {
            byte[] header = new byte[HEADER_SIZE];
            in.readFully(header);
            ByteBuffer words = ByteBuffer.wrap(header);
            if (words.getInt() != MAGIC || words.getInt() != doc.ordinal()) throw new IOException("format");
            long saved = words.getLong();
            int length = words.getInt();
            if (saved <= 0 || length < 1 || length > doc.maxBytes ||
                    file.length() != HEADER_SIZE + HASH_SIZE + length) throw new IOException("length");
            byte[] body = new byte[length], hash = new byte[HASH_SIZE];
            in.readFully(body);
            in.readFully(hash);
            if (in.read() != -1 || !MessageDigest.isEqual(checksum(header, body), hash))
                throw new IOException("checksum");
            return new Record(saved, body);
        }
    }

    /** Only evict our own three disk records and their unfinished temporary files. */
    boolean evict() {
        boolean ok=true;
        for (Document d : Document.values()) {
            for (File file : new File[]{path(d), new File(dir,d.key()+".v1.pending")}) {
                try {
                    if (file.exists() && (!file.isFile() || !file.delete())) ok=false;
                } catch (SecurityException denied) { ok=false; }
            }
        }
        return ok;
    }

    void write(Document doc, long saved, byte[] body) throws IOException {
        if (body.length == 0 || body.length > doc.maxBytes) throw new IOException("size");
        if (!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) throw new IOException("directory");
        File temp = new File(dir, doc.key() + ".v1.pending");
        byte[] header = ByteBuffer.allocate(HEADER_SIZE).putInt(MAGIC).putInt(doc.ordinal())
                .putLong(saved).putInt(body.length).array();
        boolean replaced = false;
        try {
            try (FileOutputStream stream = new FileOutputStream(temp);
                 DataOutputStream out = new DataOutputStream(stream)) {
                out.write(header);
                out.write(body);
                out.write(checksum(header, body));
                out.flush();
                stream.getFD().sync();
            }
            // Android app-private storage: same-directory rename(2), never delete the old file first.
            // Android/Linux rename(2) replaces atomically. Desktop Windows File.renameTo
            // does not reliably replace an existing file. Keep the Android API23 code path
            // and isolate java.nio in a desktop-only nested class (unloaded on Android).
            if (System.getProperty("os.name","").startsWith("Windows")) {
                WindowsAtomicReplace.move(temp,path(doc));
                replaced=true;
            } else replaced = temp.renameTo(path(doc));
            if (!replaced) throw new IOException("rename");
        } finally {
            if (!replaced && temp.isFile()) temp.delete(); // A leftover pending file is ignored at open.
        }
    }

    private static final class WindowsAtomicReplace {
        static void move(File source,File target) throws IOException {
            // No delete-first fallback. If atomic move is unavailable, fail and preserve
            // the previous record rather than risking a torn update.
            java.nio.file.Files.move(source.toPath(),target.toPath(),
                java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static byte[] checksum(byte[] prefix, byte[] data) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            sha.update(prefix);
            return sha.digest(data);
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
    static String hash(byte[] input) {
        String digits = "0123456789abcdef";
        StringBuilder hex = new StringBuilder(64);
        for (byte b : checksum(new byte[0], input))
            hex.append(digits.charAt((b & 255) >> 4)).append(digits.charAt(b & 15));
        return hex.toString();
    }
}
