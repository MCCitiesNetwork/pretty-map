package com.minecraftcitiesnetwork.prettymap.web;

import com.minecraftcitiesnetwork.prettymap.store.Pack;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What a module adds to the page: scripts, styles and pictures. They lie in the folder {@code page/<name>} of the module's
 * jar. The page loads {@code <name>.js} and {@code <name>.css}, and whatever else those name in quotes, such as
 * {@code './list.js'}. Scripts find those of PrettyMap one folder up, such as {@code '../parts.js'}. The owner of the server may
 * have a file of their own in place of any of them, in {@code settings/page}.
 */
public final class PagePart {

    private static final Pattern NAME = Pattern.compile("[a-z0-9-]+");
    private static final Pattern FILE = Pattern.compile("(['\"])\\./([a-z0-9-]+\\.(?:js|css|svg|png|webp))\\1");

    /** The owner of the server is told to keep files of their own in a folder of this name. */
    private static final String OF_OWNER = "own";

    private final String name;
    private final Pictures pictures;
    /** As they are, by their names. */
    private final Map<String, byte[]> files = new TreeMap<>();
    private final Map<String, byte[]> packed = new TreeMap<>();

    /** Pictures that are not in the jar, such as the faces of players. */
    @FunctionalInterface
    public interface Pictures {

        /**
         * The PNG file with this key, or null when there is none. Pages ask for {@code data/parts/<name>/<key>.png} and
         * keep it for good, so another picture needs another key. Called from any thread.
         */
        byte @Nullable [] read(@NotNull String key) throws IOException;
    }

    /**
     * Reads the files at once, so none of them is asked for after the module's jar is closed.
     *
     * @param name small letters, digits and dashes
     * @param home any class of the module, to find its jar
     */
    public PagePart(@NotNull String name, @NotNull Class<?> home, @NotNull Pictures pictures) throws IOException {
        if (!NAME.matcher(name).matches() || name.equals(OF_OWNER)) {
            throw new IllegalArgumentException("No name for a part of the page: " + name);
        }
        this.name = name;
        this.pictures = pictures;
        Deque<String> wanted = new ArrayDeque<>();
        wanted.add(script());
        wanted.add(style());
        while (!wanted.isEmpty()) {
            String file = wanted.remove();
            if (this.files.containsKey(file)) {
                continue;
            }
            byte[] content = read(home, "/page/" + name + "/" + file);
            this.files.put(file, content);
            this.packed.put(file, Pack.zip(content));
            if (file.endsWith(".js")) {
                Matcher names = FILE.matcher(new String(content, StandardCharsets.UTF_8));
                names.results().forEach(found -> wanted.add(found.group(2)));
            }
        }
    }

    private static byte @NotNull [] read(@NotNull Class<?> home, @NotNull String path) throws IOException {
        try (InputStream in = home.getResourceAsStream(path)) {
            if (in == null) {
                throw new IOException("The module has no file " + path);
            }
            return in.readAllBytes();
        }
    }

    public @NotNull String name() {
        return this.name;
    }

    @NotNull String script() {
        return this.name + ".js";
    }

    @NotNull String style() {
        return this.name + ".css";
    }

    @NotNull Map<String, byte[]> files() {
        return this.files;
    }

    /** The packed file, or null. */
    byte @Nullable [] packed(@NotNull String file) {
        return this.packed.get(file);
    }

    byte @Nullable [] picture(@NotNull String key) throws IOException {
        return this.pictures.read(key);
    }
}
