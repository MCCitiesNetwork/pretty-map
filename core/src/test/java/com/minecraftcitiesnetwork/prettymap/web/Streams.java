package com.minecraftcitiesnetwork.prettymap.web;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import org.jetbrains.annotations.NotNull;

/** A connection with HTTP/2, letter by letter, for what no browser does. Each request has an odd number, which has to be higher than those before. */
final class Streams implements AutoCloseable {

    static final int DATA = 0;
    static final int HEADERS = 1;
    static final int END = 7;
    private static final int LAST = 1;

    /** One part of what goes over the connection. */
    record Frame(int type, int flags, int stream, byte @NotNull [] content) {

        boolean isLast() {
            return this.type < 2 && (this.flags & LAST) != 0;
        }
    }

    private final Socket socket;
    private final OutputStream out;
    private final DataInputStream in;

    /** @param window how much of each answer the server may send before it hears that somebody takes it */
    Streams(int port, int window) throws IOException {
        this.socket = new Socket("127.0.0.1", port);
        // Or Linux waits 40 ms with each small message
        this.socket.setTcpNoDelay(true);
        // Nothing else ends a test that waits here in vain
        this.socket.setSoTimeout(15_000);
        this.out = this.socket.getOutputStream();
        this.in = new DataInputStream(new BufferedInputStream(this.socket.getInputStream()));
        this.out.write("PRI * HTTP/2.0\r\n\r\nSM\r\n\r\n".getBytes(StandardCharsets.UTF_8));
        this.out.write(frame(4, 0, 0, ByteBuffer.allocate(6).putShort((short) 4).putInt(window).array()));
    }

    static byte @NotNull [] frame(int type, int flags, int stream, byte @NotNull ... content) {
        return ByteBuffer.allocate(9 + content.length).putShort((short) (content.length >> 8)).put((byte) content.length).put((byte) type).put((byte) flags)
                .putInt(stream).put(content).array();
    }

    /** @param headers names and values, in turns */
    void ask(int stream, @NotNull String path, @NotNull String... headers) throws IOException {
        // GET http
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        all.write(0x82);
        all.write(0x86);
        all.write(4);
        text(all, path);
        all.write(1);
        text(all, "a");
        for (int i = 0; i < headers.length; i += 2) {
            all.write(0);
            text(all, headers[i]);
            text(all, headers[i + 1]);
        }
        this.out.write(frame(HEADERS, 5, stream, all.toByteArray()));
    }

    private static void text(@NotNull ByteArrayOutputStream all, @NotNull String text) {
        // Longer ones are written in another way
        if (text.length() > 126) {
            throw new IllegalArgumentException(text);
        }
        all.write(text.length());
        all.writeBytes(text.getBytes(StandardCharsets.US_ASCII));
    }

    void takeBack(int stream) throws IOException {
        this.out.write(frame(3, 0, stream, (byte) 0, (byte) 0, (byte) 0, (byte) 8));
    }

    @NotNull Frame next() throws IOException {
        int length = this.in.readUnsignedShort() << 8 | this.in.readUnsignedByte();
        int type = this.in.readUnsignedByte();
        int flags = this.in.readUnsignedByte();
        int stream = this.in.readInt();
        return new Frame(type, flags, stream, this.in.readNBytes(length));
    }

    /** The headers of an answer, packed. Whatever belongs to others is left out. */
    @NotNull Frame headersOf(int stream) throws IOException {
        Frame next = next();
        while (next.type() != HEADERS || next.stream() != stream) {
            next = next();
        }
        return next;
    }

    @Override
    public void close() throws IOException {
        this.socket.close();
    }
}
