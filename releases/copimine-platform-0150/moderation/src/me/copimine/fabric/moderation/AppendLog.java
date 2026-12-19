package me.copimine.fabric.moderation;

import com.google.gson.Gson;
import java.io.*;
import java.nio.*;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Objects;
import java.util.function.*;
import static java.nio.file.StandardOpenOption.*;

/** Append-only and deliberately fail-closed on a corrupt/torn or oversized log. */
final class AppendLog<T> implements AutoCloseable {
    private static final Gson JSON = new Gson();
    private final FileChannel out;
    private final Class<T> type;
    private final ToLongFunction<T> sequence;
    private final Predicate<T> valid;
    private final long limit;
    private long position, next = 1;
    private boolean healthy = true;

    AppendLog(Path path, Class<T> type, ToLongFunction<T> sequence, Predicate<T> valid,
              long limit, Consumer<T> load) throws IOException {
        this.type = type; this.sequence = sequence; this.valid = valid; this.limit = limit;
        if (Files.exists(path, LinkOption.NOFOLLOW_LINKS) && !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("not a regular audit file");
        try (FileChannel in = FileChannel.open(path, CREATE, READ, WRITE, LinkOption.NOFOLLOW_LINKS)) {
            position = in.size();
            if (position > limit) throw new IOException("audit size cap");
            if (position > 0) {
                var last = ByteBuffer.allocate(1);
                if (in.read(last, position - 1) != 1 || last.array()[0] != '\n')
                    throw new IOException("incomplete audit tail");
                try (BufferedReader r = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                    String line;
                    while ((line = r.readLine()) != null) {
                        if (line.length() > 4096) throw new IOException("oversized audit row");
                        try {
                            var row = JSON.fromJson(line, type);
                            if (row == null || !valid.test(row) || sequence.applyAsLong(row) != next)
                                throw new IOException("invalid audit sequence/schema");
                            load.accept(row); next++;
                        } catch (RuntimeException e) {
                            throw new IOException("audit row cannot be replayed", e);
                        }
                    }
                }
            }
        }
        out = FileChannel.open(path, APPEND, WRITE, LinkOption.NOFOLLOW_LINKS);
    }
    long nextSequence() { return next; }
    boolean healthy() { return healthy && out.isOpen(); }
    T add(LongFunction<T> make, boolean durable) throws IOException {
        if (!healthy()) throw new IOException("audit unavailable");
        var row = Objects.requireNonNull(make.apply(next));
        if (!valid.test(row) || sequence.applyAsLong(row) != next) throw new IllegalArgumentException("audit schema");
        var bytes = (JSON.toJson(row) + "\n").getBytes(StandardCharsets.UTF_8);
        if (bytes.length > 4096 || position + bytes.length > limit) {
            healthy = false;
            throw new IOException("audit quota exhausted");
        }
        try {
            if (out.size() != position) throw new IOException("audit file changed outside the writer");
            ByteBuffer buffer = ByteBuffer.wrap(bytes);
            while (buffer.hasRemaining()) if (out.write(buffer) <= 0) throw new IOException("short audit write");
            if (durable) out.force(false);
        } catch (IOException e) { healthy = false; throw e; }
        position += bytes.length; next++;
        return row;
    }
    void flush() throws IOException {
        if (!healthy()) throw new IOException("audit unavailable");
        try { out.force(false); } catch (IOException e) { healthy = false; throw e; }
    }
    public void close() throws IOException { try { if (healthy()) flush(); } finally { out.close(); } }
}
