package com.minecraftcitiesnetwork.prettymap.store;

import java.io.IOException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import org.jetbrains.annotations.NotNull;

/** How much room a folder takes on the disk. Asking for the size of a file takes many times as long as finding its name, so of a large folder only some are asked. */
public final class DiskUse {

    /** Disks give files whole blocks. */
    private static final long BLOCK = 4096;
    private static final int ASK_ALL = 10_000;
    private static final int ASK_ONE_OF = 64;

    private DiskUse() {
    }

    /** In bytes, for large folders roughly. Takes a second or two with a million files. */
    public static long of(@NotNull Path folder) throws IOException {
        return of(folder, ASK_ALL);
    }

    static long of(@NotNull Path folder, int askAll) throws IOException {
        long sum = 0;
        long sample = 0;
        int files = 0;
        try (DirectoryStream<Path> all = Files.newDirectoryStream(folder)) {
            for (Path one : all) {
                files++;
                if (files > askAll && files % ASK_ONE_OF != 0) {
                    continue;
                }
                try {
                    BasicFileAttributes about = Files.readAttributes(one, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                    if (about.isDirectory()) {
                        sum += of(one, askAll);
                    } else if (files > askAll) {
                        sample += Math.ceilDiv(about.size(), BLOCK) * BLOCK;
                    } else {
                        sum += Math.ceilDiv(about.size(), BLOCK) * BLOCK;
                    }
                } catch (NoSuchFileException ex) {
                    // The map goes on changing meanwhile
                    continue;
                }
            }
        } catch (DirectoryIteratorException ex) {
            throw ex.getCause();
        }
        return sum + sample * ASK_ONE_OF;
    }
}
