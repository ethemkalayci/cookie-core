package be.cookies.studio.core.discord;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.EOFException;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.AsynchronousFileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Discord's documented local RPC protocol over its Windows named pipe. Only the public application
 * id is sent: no account, token or network access. Overlapped I/O lets the reader wait for Discord
 * without blocking writes, which a RandomAccessFile on a pipe would do.
 */
final class DiscordIpc implements DiscordPublisher.Link {
    static final String APPLICATION_ID = "1585643192496300065";
    private static final String PIPE = "\\\\.\\pipe\\discord-ipc-";
    private static final int HANDSHAKE = 0, FRAME = 1, CLOSE = 2, PING = 3, PONG = 4;
    private static final int MAX_FRAME = 1 << 20;
    private static final int TIMEOUT_SECONDS = 5;

    private final AsynchronousFileChannel channel;
    private final CompletableFuture<Void> ready = new CompletableFuture<>();
    private final CompletableFuture<Void> closed = new CompletableFuture<>();
    private final ConcurrentHashMap<String, CompletableFuture<JsonObject>> pending =
            new ConcurrentHashMap<>();

    private DiscordIpc(AsynchronousFileChannel channel) {
        this.channel = channel;
    }

    /** Tries the ten pipes Discord may own (stable, PTB, Canary or a second client). */
    static DiscordIpc connect() throws IOException {
        IOException failure = new IOException("Discord introuvable");
        for (int i = 0; i < 10; i++) {
            try {
                return connect(Path.of(PIPE + i));
            } catch (InterruptedIOException interrupted) {
                throw interrupted;
            } catch (IOException unavailable) {
                failure.addSuppressed(unavailable);
            }
        }
        throw failure;
    }

    private static DiscordIpc connect(Path pipe) throws IOException {
        var ipc =
                new DiscordIpc(
                        AsynchronousFileChannel.open(
                                pipe, StandardOpenOption.READ, StandardOpenOption.WRITE));
        try {
            Thread.ofVirtual().name("discord-reader").start(ipc::read);
            var hello = new JsonObject();
            hello.addProperty("v", 1);
            hello.addProperty("client_id", APPLICATION_ID);
            ipc.write(HANDSHAKE, hello.toString());
            await(ipc.ready);
            return ipc;
        } catch (IOException | RuntimeException failure) {
            ipc.close();
            throw failure;
        }
    }

    @Override
    public boolean publish(DiscordActivity activity) throws IOException {
        String nonce = UUID.randomUUID().toString();
        var args = new JsonObject();
        args.addProperty("pid", ProcessHandle.current().pid());
        if (activity != null) args.add("activity", activity.json());
        var command = new JsonObject();
        command.addProperty("cmd", "SET_ACTIVITY");
        command.add("args", args);
        command.addProperty("nonce", nonce);
        var answer = new CompletableFuture<JsonObject>();
        pending.put(nonce, answer);
        try {
            if (closed.isDone()) throw new EOFException("Discord fermé");
            write(FRAME, command.toString());
            return imageKnown(activity, await(answer));
        } finally {
            pending.remove(nonce);
        }
    }

    /** Discord accepts unknown pictures but leaves them out of its answer. */
    static boolean imageKnown(DiscordActivity activity, JsonObject answer) throws IOException {
        if (answer.has("evt")
                && answer.get("evt").isJsonPrimitive()
                && answer.get("evt").getAsString().equals("ERROR"))
            throw new IOException("Activité refusée par Discord");
        if (activity == null || !answer.has("data") || !answer.get("data").isJsonObject())
            return true;
        var data = answer.getAsJsonObject("data");
        return data.has("assets")
                && data.get("assets").isJsonObject()
                && data.getAsJsonObject("assets").has("large_image");
    }

    @Override
    public CompletableFuture<Void> closed() {
        return closed;
    }

    /** Closing the pipe is enough for Discord to remove the activity. */
    @Override
    public void close() {
        try {
            channel.close();
        } catch (IOException ignored) {
            // The pipe is already gone.
        }
        end(new EOFException("Connexion Discord fermée"));
    }

    private void end(IOException reason) {
        ready.completeExceptionally(reason);
        closed.complete(null);
        for (var answer : pending.values()) answer.completeExceptionally(reason);
    }

    private void read() {
        try {
            while (true) {
                var header = read(8);
                int operation = header.getInt(), length = header.getInt();
                if (length < 0 || length > MAX_FRAME) throw new IOException("Trame Discord invalide");
                String body = StandardCharsets.UTF_8.decode(read(length)).toString();
                if (operation == CLOSE) throw new EOFException("Connexion refusée par Discord");
                if (operation == PING) write(PONG, body);
                if (operation == FRAME) receive(JsonParser.parseString(body).getAsJsonObject());
            }
        } catch (IOException | RuntimeException failure) {
            close();
        }
    }

    private void receive(JsonObject frame) {
        if (frame.has("nonce") && frame.get("nonce").isJsonPrimitive()) {
            var answer = pending.get(frame.get("nonce").getAsString());
            if (answer != null) answer.complete(frame);
        } else if (frame.has("evt")
                && frame.get("evt").isJsonPrimitive()
                && frame.get("evt").getAsString().equals("READY")) ready.complete(null);
    }

    private ByteBuffer read(int length) throws IOException {
        var buffer = ByteBuffer.allocate(length).order(ByteOrder.LITTLE_ENDIAN);
        while (buffer.hasRemaining()) {
            try {
                if (channel.read(buffer, 0).get() < 0) throw new EOFException("Discord fermé");
            } catch (InterruptedException interrupted) {
                throw new InterruptedIOException();
            } catch (ExecutionException failure) {
                throw new IOException("Lecture Discord impossible", failure.getCause());
            }
        }
        return buffer.flip();
    }

    /** Whole frames only: the reader may answer a ping while an activity is being sent. */
    private synchronized void write(int operation, String json) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        var frame =
                ByteBuffer.allocate(8 + body.length)
                        .order(ByteOrder.LITTLE_ENDIAN)
                        .putInt(operation)
                        .putInt(body.length)
                        .put(body)
                        .flip();
        while (frame.hasRemaining()) await(channel.write(frame, 0));
    }

    private static <T> T await(Future<T> result) throws IOException {
        try {
            return result.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException();
        } catch (TimeoutException silent) {
            throw new IOException("Discord ne répond pas", silent);
        } catch (ExecutionException failure) {
            throw new IOException("Échange Discord interrompu", failure.getCause());
        }
    }
}
