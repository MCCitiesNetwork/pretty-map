package com.minecraftcitiesnetwork.prettymap.shape;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileVisitOption;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;
import java.util.zip.ZipFile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The resource packs that the owner names. The map has them open all the time, but an owner may write over them, and an open zip
 * that changes gives nonsense. So the map reads copies of zips. Folders it reads as they are, as each of their files stands alone.
 * One thread at a time.
 */
public final class PackCopies {

    private static final String ENDING = ".zip";

    private final Path folder;
    private final Logger logger;
    /** What the packs were like when they were read last. Null when they have to be read again in any case. */
    private @Nullable List<String> state;

    /** @param folder where the copies go. Nothing else may lie there */
    public PackCopies(@NotNull Path folder, @NotNull Logger logger) {
        this.folder = folder;
        this.logger = logger;
    }

    /**
     * For the start: all packs that can be read, and nobody reads older copies any more.
     *
     * @param problems hears of the others
     */
    public @NotNull List<Path> open(@NotNull List<String> names, @NotNull Consumer<String> problems) {
        List<String> now;
        try {
            now = stateOf(names);
        } catch (IOException ex) {
            // Whichever it is will be named below, or be read by then
            now = null;
        }
        List<Path> packs = new ArrayList<>();
        boolean isComplete = true;
        for (String name : names) {
            try {
                packs.add(read(name));
            } catch (IOException ex) {
                isComplete = false;
                problems.accept(ex.getMessage());
            }
        }
        this.state = isComplete ? now : null;
        deleteOthers(packs);
        return packs;
    }

    private void deleteOthers(@NotNull List<Path> packs) {
        if (Files.notExists(this.folder)) {
            return;
        }
        try (DirectoryStream<Path> copies = Files.newDirectoryStream(this.folder)) {
            for (Path copy : copies) {
                if (!packs.contains(copy)) {
                    Files.deleteIfExists(copy);
                }
            }
        } catch (IOException | DirectoryIteratorException ex) {
            this.logger.log(Level.FINE, "Some old copies of resource packs stay until the next start", ex);
        }
    }

    /**
     * Looks whether there is anything new, by the names, sizes and times of all files.
     *
     * @return null when all is as it was
     * @throws IOException says which pack cannot be read. The next time looks again then
     */
    public @Nullable List<Path> renew(@NotNull List<String> names) throws IOException {
        List<String> now = stateOf(names);
        if (now.equals(this.state)) {
            return null;
        }
        List<Path> packs = new ArrayList<>();
        for (String name : names) {
            packs.add(read(name));
        }
        this.state = now;
        return packs;
    }

    private static @NotNull List<String> stateOf(@NotNull List<String> names) throws IOException {
        List<String> state = new ArrayList<>();
        for (String name : names) {
            state.add(name);
            Path pack = pathOf(name);
            if (Files.exists(pack)) {
                try (Stream<Path> files = Files.walk(pack, FileVisitOption.FOLLOW_LINKS)) {
                    files.filter(Files::isRegularFile).map(PackCopies::stateOf).sorted().forEach(state::add);
                } catch (UncheckedIOException ex) {
                    throw new IOException("The resource pack " + name + " cannot be read: " + ex.getMessage() + ".", ex);
                }
            }
        }
        return state;
    }

    private static @NotNull String stateOf(@NotNull Path file) {
        return file + " " + file.toFile().length() + " " + file.toFile().lastModified();
    }

    private static @NotNull Path pathOf(@NotNull String name) throws IOException {
        try {
            return Path.of(name);
        } catch (InvalidPathException ex) {
            throw new IOException("There can be no resource pack at " + name + ".", ex);
        }
    }

    private @NotNull Path read(@NotNull String name) throws IOException {
        Path pack = pathOf(name);
        if (Files.isDirectory(pack)) {
            return pack;
        }
        if (Files.notExists(pack)) {
            throw new IOException("There is no resource pack at " + name + ".");
        }
        try {
            return copy(pack);
        } catch (IOException ex) {
            throw new IOException("The resource pack " + name + " cannot be read: " + ex.getMessage() + ".", ex);
        }
    }

    private @NotNull Path copy(@NotNull Path pack) throws IOException {
        Files.createDirectories(this.folder);
        Path half = this.folder.resolve("new.tmp");
        String before = stateOf(pack);
        MessageDigest sum;
        try {
            sum = MessageDigest.getInstance("SHA-1");
        } catch (NoSuchAlgorithmException ex) {
            throw new IOException(ex);
        }
        try (InputStream in = new DigestInputStream(Files.newInputStream(pack), sum); OutputStream out = Files.newOutputStream(half)) {
            in.transferTo(out);
        }
        try (ZipFile zip = new ZipFile(half.toFile())) {
            if (zip.size() == 0) {
                throw new IOException("it is empty");
            }
        }
        if (!before.equals(stateOf(pack))) {
            throw new IOException("it is just being written");
        }
        Path copy = this.folder.resolve(HexFormat.of().formatHex(sum.digest()) + ENDING);
        if (Files.exists(copy)) {
            // The map may have it open
            Files.delete(half);
            return copy;
        }
        return Files.move(half, copy, StandardCopyOption.REPLACE_EXISTING);
    }
}
