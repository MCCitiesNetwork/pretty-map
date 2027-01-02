package com.minecraftcitiesnetwork.prettymap.shape;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** What is in a resource pack, by names with slashes in between. */
interface PackFiles extends Closeable {

    boolean has(@NotNull String name);

    /** Null when there is no such file. */
    byte @Nullable [] read(@NotNull String name) throws IOException;

    /** @param pack a folder or a zip */
    static @NotNull PackFiles open(@NotNull Path pack) throws IOException {
        return Files.isDirectory(pack) ? new Folder(pack) : new Zip(new ZipFile(pack.toFile()));
    }

    /** @param folder with what is in the pack */
    record Folder(@NotNull Path folder) implements PackFiles {

        @Override
        public boolean has(@NotNull String name) {
            return Files.exists(this.folder.resolve(name));
        }

        @Override
        public byte @Nullable [] read(@NotNull String name) throws IOException {
            return has(name) ? Files.readAllBytes(this.folder.resolve(name)) : null;
        }

        @Override
        public void close() {
        }
    }

    /** @param zip opens four times as quickly as the file system that Java makes of one, and takes a quarter of its memory */
    record Zip(@NotNull ZipFile zip) implements PackFiles {

        @Override
        public boolean has(@NotNull String name) {
            return this.zip.getEntry(name) != null;
        }

        @Override
        public byte @Nullable [] read(@NotNull String name) throws IOException {
            ZipEntry file = this.zip.getEntry(name);
            if (file == null || file.isDirectory()) {
                return null;
            }
            try (InputStream in = this.zip.getInputStream(file)) {
                return in.readAllBytes();
            }
        }

        @Override
        public void close() throws IOException {
            this.zip.close();
        }
    }
}
