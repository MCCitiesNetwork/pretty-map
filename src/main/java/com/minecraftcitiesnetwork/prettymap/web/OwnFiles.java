package com.minecraftcitiesnetwork.prettymap.web;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitOption;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What the owner of the server has written for the page: {@code settings/page}, all of it read at once. The web server only looks
 * here and never at the disk, so no address leads anywhere else. Links are not followed.
 *
 * @param files    by their names from that folder, such as {@code players/players.css}
 * @param problems which files were left out, and why, for the owner
 */
record OwnFiles(@NotNull Map<String, OwnFile> files, @NotNull List<String> problems) {

    static final OwnFiles NONE = new OwnFiles(Map.of(), List.of());

    static final String FOLDER = "page";
    static final String STYLE = "style.css";
    static final int LARGEST = 5 * 1024 * 1024;
    /** What comes with every page that is opened. */
    static final int LARGEST_HTML = 200 * 1024;
    private static final int LARGEST_ALL = 20 * 1024 * 1024;
    private static final int MOST = 500;
    private static final int DEEPEST = 5;
    private static final Pattern FOLDER_NAME = Pattern.compile("[a-z0-9_-]+");
    private static final Pattern FILE_NAME = Pattern.compile("[a-z0-9_-]+(?:\\.[a-z0-9_-]+)+");
    /** {@link MapServer} knows the type of each. */
    static final Set<String> ENDINGS = Set.of("js", "css", "html", "json", "svg", "png", "jpg", "jpeg", "webp", "avif", "gif", "woff2", "woff", "ttf");
    /** What the map answers itself, so that a file of this name could not be reached. */
    private static final Set<String> TAKEN = Set.of("map.json", "markers.json", "app.png", MapServer.ICON_OF_SERVER, MapServer.PREVIEW,
            "data", "icons", "api", "page");

    /**
     * Never fails: whatever cannot be read is left out, and stands in {@link #problems}.
     *
     * @param settings the folder of the owner's settings
     * @param style    their CSS, if there is too much of it for index.html, or an empty text
     */
    static @NotNull OwnFiles read(@NotNull Path settings, @NotNull String style) {
        Reader reader = new Reader(settings.resolve(FOLDER));
        reader.read();
        if (!style.isEmpty()) {
            reader.files.put(STYLE, new OwnFile(style.getBytes(StandardCharsets.UTF_8), null, List.of()));
        }
        return new OwnFiles(Collections.unmodifiableMap(reader.files), List.copyOf(reader.problems));
    }

    /**
     * Puts a copy of a file of the page into the folder, for the owner to change. Fails when there is one already.
     *
     * @param name one of {@link PageFiles#originals}
     */
    static @NotNull Path copy(@NotNull Path settings, @NotNull String name, byte @NotNull [] original, @NotNull String version) throws IOException {
        Path folder = settings.resolve(FOLDER);
        Path file = folder.resolve(name);
        for (Path parent = file.getParent(); !parent.equals(settings); parent = parent.getParent()) {
            if (Files.isSymbolicLink(parent)) {
                throw new IOException(parent + " is a link, and links are not followed");
            }
        }
        Files.createDirectories(file.getParent());
        Files.write(file, Origin.mark(name, original, version), StandardOpenOption.CREATE_NEW);
        return file;
    }

    private static final class Reader extends SimpleFileVisitor<Path> {

        private final Path folder;
        private final Map<String, Long> found = new TreeMap<>();
        private final Map<String, OwnFile> files = new TreeMap<>();
        private final List<String> problems = new ArrayList<>();

        private Reader(@NotNull Path folder) {
            this.folder = folder;
        }

        private void read() {
            if (Files.notExists(this.folder, LinkOption.NOFOLLOW_LINKS)) {
                return;
            }
            try {
                Files.walkFileTree(this.folder, EnumSet.noneOf(FileVisitOption.class), DEEPEST, this);
            } catch (IOException | UncheckedIOException ex) {
                leaveOut("", "It cannot be read: " + ex.getMessage());
            }
            long left = LARGEST_ALL;
            for (Map.Entry<String, Long> file : this.found.entrySet()) {
                if (this.files.size() == MOST || file.getValue() > left) {
                    leaveOut(file.getKey(), "All files together may have " + LARGEST_ALL / 1024 / 1024 + " MB, and there may be " + MOST + " of them.");
                    continue;
                }
                try (InputStream in = Files.newInputStream(this.folder.resolve(file.getKey()), LinkOption.NOFOLLOW_LINKS)) {
                    byte[] content = in.readNBytes(largest(file.getKey()));
                    this.files.put(file.getKey(), OwnFile.of(file.getKey(), content));
                    left -= content.length;
                } catch (IOException ex) {
                    leaveOut(file.getKey(), "It cannot be read (" + ex.getClass().getSimpleName() + ").");
                }
            }
        }

        private void leaveOut(@NotNull String name, @NotNull String why) {
            this.problems.add("settings/" + FOLDER + (name.isEmpty() ? "" : "/" + name) + " is not used. " + why);
        }

        private @NotNull String nameOf(@NotNull Path file) {
            return this.folder.relativize(file).toString().replace('\\', '/');
        }

        private static int largest(@NotNull String name) {
            return name.equals(PageEdition.INDEX) || name.equals(PageEdition.EXTRA_HTML) ? LARGEST_HTML : LARGEST;
        }

        @Override
        public @NotNull FileVisitResult preVisitDirectory(@NotNull Path directory, @NotNull BasicFileAttributes about) {
            if (directory.equals(this.folder)) {
                return FileVisitResult.CONTINUE;
            }
            String name = nameOf(directory);
            // Such as .git
            if (directory.getFileName().toString().startsWith(".")) {
                return FileVisitResult.SKIP_SUBTREE;
            }
            String why = about.isOther() ? "It is a link, and links are not followed."
                    : TAKEN.contains(name) ? "The map has addresses of its own that begin like this. Give the folder another name."
                    : FOLDER_NAME.matcher(directory.getFileName().toString()).matches() ? null
                    : "Names may have small letters, digits, dashes and underscores.";
            if (why == null) {
                return FileVisitResult.CONTINUE;
            }
            leaveOut(name, why);
            return FileVisitResult.SKIP_SUBTREE;
        }

        @Override
        public @NotNull FileVisitResult visitFile(@NotNull Path file, @NotNull BasicFileAttributes about) {
            if (!file.getFileName().toString().startsWith(".")) {
                String why = whyNot(nameOf(file), file.getFileName().toString(), about);
                if (why == null) {
                    this.found.put(nameOf(file), about.size());
                } else {
                    leaveOut(nameOf(file), why);
                }
            }
            return FileVisitResult.CONTINUE;
        }

        @Override
        public @NotNull FileVisitResult visitFileFailed(@NotNull Path file, @NotNull IOException why) {
            leaveOut(nameOf(file), "It cannot be read (" + why.getClass().getSimpleName() + ").");
            return FileVisitResult.CONTINUE;
        }

        private static @Nullable String whyNot(@NotNull String path, @NotNull String name, @NotNull BasicFileAttributes about) {
            if (about.isSymbolicLink()) {
                return "It is a link, and links are not followed.";
            }
            if (about.isDirectory()) {
                return "It lies too deep: there may be " + (DEEPEST - 1) + " folders in each other.";
            }
            if (!about.isRegularFile()) {
                return "It is no file.";
            }
            if (path.equals(STYLE)) {
                return "This one lies one folder up: settings/" + STYLE + ".";
            }
            if (TAKEN.contains(path)) {
                return "The map answers at this address itself. Give the file another name.";
            }
            if (!FILE_NAME.matcher(name).matches()) {
                return "Names may have small letters, digits, dashes and underscores, and need an ending.";
            }
            if (!ENDINGS.contains(name.substring(name.lastIndexOf('.') + 1))) {
                return "The page can load only " + String.join(", ", ENDINGS.stream().sorted().toList()) + ".";
            }
            int largest = largest(path);
            return about.size() <= largest ? null : "It may have " + (largest < 1024 * 1024 ? largest / 1024 + " KB." : largest / 1024 / 1024 + " MB.");
        }
    }
}
