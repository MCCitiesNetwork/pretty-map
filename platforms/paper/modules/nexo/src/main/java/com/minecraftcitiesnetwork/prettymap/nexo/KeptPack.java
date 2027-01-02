package com.minecraftcitiesnetwork.prettymap.nexo;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.zip.ZipFile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A copy of the resource pack that Nexo has made last. Nexo makes it anew with each start, which takes a while and
 * overwrites the file. With a copy the map knows from the beginning how everything looks, and draws nothing twice.
 */
final class KeptPack {

    private static final String NAME = "pack-";
    private static final String ENDING = ".zip";

    private final Path folder;
    private final Path original;
    /** Null while there is none. */
    private volatile Path kept;

    /** @param original where Nexo puts it */
    KeptPack(@NotNull Path folder, @NotNull Path original) {
        this.folder = folder;
        this.original = original;
    }

    /** The copy from the last time, or null. Clears older ones away. */
    @Nullable Path open() throws IOException {
        Files.createDirectories(this.folder);
        List<Path> all = new ArrayList<>();
        try (DirectoryStream<Path> files = Files.newDirectoryStream(this.folder, NAME + "*" + ENDING)) {
            files.forEach(all::add);
        }
        all.sort(Comparator.comparing(file -> file.toFile().lastModified()));
        for (int i = 0; i < all.size() - 1; i++) {
            Files.deleteIfExists(all.get(i));
        }
        this.kept = all.isEmpty() ? null : all.getLast();
        return this.kept;
    }

    /** Copies the pack when it is another one than the last. Returns the copy then, and otherwise null. One at a time. */
    synchronized @Nullable Path renew() throws IOException {
        if (Files.notExists(this.original)) {
            return null;
        }
        Path half = this.folder.resolve("new.tmp");
        Files.copy(this.original, half, StandardCopyOption.REPLACE_EXISTING);
        // Fails when Nexo is still writing it, and then says when it is finished
        try (ZipFile zip = new ZipFile(half.toFile())) {
            if (zip.size() == 0) {
                return null;
            }
        }
        Path file = this.folder.resolve(NAME + sum(half) + ENDING);
        if (file.equals(this.kept)) {
            Files.delete(half);
            return null;
        }
        Files.move(half, file, StandardCopyOption.REPLACE_EXISTING);
        this.kept = file;
        return file;
    }

    private static @NotNull String sum(@NotNull Path file) throws IOException {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(Files.readAllBytes(file)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IOException(ex);
        }
    }
}
