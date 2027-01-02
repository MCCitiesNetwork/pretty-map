package com.minecraftcitiesnetwork.prettymap.store;

import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.zip.Deflater;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import org.jetbrains.annotations.NotNull;

/** Writes small files in one go, so that nobody ever reads half of one. */
public final class Pack {

    /** Something that is written piece by piece, so that it never has to be in memory as a whole. */
    @FunctionalInterface
    public interface Content {

        void writeTo(@NotNull OutputStream out) throws IOException;
    }

    private Pack() {
    }

    public static byte @NotNull [] zip(byte @NotNull [] content) throws IOException {
        return zip(out -> out.write(content));
    }

    public static byte @NotNull [] zip(@NotNull Content content) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(8192);
        try (GZIPOutputStream zip = new GZIPOutputStream(out, 8192) {
            {
                this.def.setLevel(Deflater.DEFAULT_COMPRESSION);
            }
        }) {
            content.writeTo(zip);
        }
        return out.toByteArray();
    }

    public static byte @NotNull [] unzip(byte @NotNull [] zipped) throws IOException {
        try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(zipped))) {
            return in.readAllBytes();
        }
    }

    public static void write(@NotNull Path file, byte @NotNull [] content) throws IOException {
        write(file, out -> out.write(content));
    }

    static void write(@NotNull Path file, @NotNull Content content) throws IOException {
        Files.createDirectories(file.getParent());
        Path fresh = file.resolveSibling(file.getFileName() + ".new");
        try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(fresh))) {
            content.writeTo(out);
        }
        try {
            Files.move(fresh, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException ex) {
            Files.move(fresh, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
