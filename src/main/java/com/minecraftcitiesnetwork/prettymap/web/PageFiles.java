package com.minecraftcitiesnetwork.prettymap.web;

import com.minecraftcitiesnetwork.prettymap.store.Pack;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.CRC32C;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The files of the page, packed once. Browsers may keep its scripts for good, as index.html names them by a folder that
 * is another one as soon as any of them is different. In there they find each other as they do without it. What modules
 * add lies there too, in a folder for each {@link PagePart}, and so do the {@link OwnFiles} of the owner.
 */
final class PageFiles {

    static final String START = "/" + PageEdition.INDEX;
    private static final Pattern NAME = Pattern.compile("/[a-z0-9-]+(\\.[a-z0-9-]+)*\\.(js|css|html|woff2|png|webp|svg)");
    private static final Pattern FOLDER = Pattern.compile("/page/([0-9a-f]{1,8})(/.+)");

    /** @param isFixed whether nothing else will ever have the same address */
    record PageFile(@NotNull String name, byte @NotNull [] packed, boolean isFixed) {
    }

    /**
     * @param shown   what visitors get
     * @param builtIn the page without files of the owner. The same as {@code shown} when it has none
     */
    private record Editions(@NotNull PageEdition shown, @NotNull PageEdition builtIn, @NotNull List<String> problems) {
    }

    /** index.html as it lies in the jar. */
    private final String plain;
    /** All files that the page can ever load, by their names with a slash before them. */
    private final Map<String, byte[]> files;
    private final Map<String, byte[]> packed = new ConcurrentHashMap<>();
    private Map<String, PagePart> parts = Map.of();
    private OwnFiles own = OwnFiles.NONE;
    private volatile Editions editions;

    PageFiles() throws IOException {
        this.plain = new String(read(START), StandardCharsets.UTF_8);
        String place = PageEdition.missingPlace(this.plain);
        if (place != null) {
            throw new IOException("index.html has no place for " + place);
        }
        this.files = filesOf(this.plain);
        show(List.of());
    }

    /** From now on the page has these parts of modules. */
    synchronized void show(@NotNull Collection<PagePart> shown) {
        this.parts = PageEdition.byName(shown);
        open();
    }

    /** From now on the page has these files of its owner, as far as it can use them. */
    synchronized void use(@NotNull OwnFiles own) {
        this.own = own;
        open();
    }

    private void open() {
        PageEdition builtIn = PageEdition.builtIn(this.plain, this.parts, versionOf(this.parts.values()));
        PageChoice choice = new PageChoice(this.own, this::original);
        if (choice.used().isEmpty()) {
            this.editions = new Editions(builtIn, builtIn, List.copyOf(choice.problems()));
        } else {
            PageEdition shown = builtIn.with(this.plain, choice.used());
            this.editions = new Editions(shown, builtIn.besides(this.plain, shown), List.copyOf(choice.problems()));
        }
    }

    /** Another one whenever any script is another one. */
    @NotNull String version() {
        return this.editions.shown.version();
    }

    /** Which files of the owner the page uses. */
    @NotNull List<String> used() {
        return List.copyOf(this.editions.shown.ownNames());
    }

    /** Which files of the owner it cannot use, and why. */
    @NotNull List<String> problems() {
        return this.editions.problems;
    }

    /** All files that the owner may have in place of ours, by their names. */
    synchronized @NotNull SortedSet<String> originals() {
        SortedSet<String> names = new TreeSet<>(Set.of(PageEdition.INDEX));
        this.files.keySet().forEach(name -> names.add(name.substring(1)));
        this.parts.values().forEach(part -> part.files().keySet().forEach(name -> names.add(part.name() + "/" + name)));
        return names;
    }

    /** One of these as it is without the owner, or null when there is no such file. */
    synchronized byte @Nullable [] original(@NotNull String name) {
        if (name.equals(PageEdition.INDEX)) {
            return this.plain.getBytes(StandardCharsets.UTF_8);
        }
        int slash = name.indexOf('/');
        PagePart part = slash < 0 ? null : this.parts.get(name.substring(0, slash));
        return part == null ? this.files.get("/" + name) : part.files().get(name.substring(slash + 1));
    }

    /**
     * index.html with this in it.
     *
     * @param tags      what chats show of the address, as HTML
     * @param isBuiltIn whether it is the page without files of the owner
     */
    @NotNull PageFile start(@NotNull MapServer.Known brought, @NotNull String tags, boolean isBuiltIn) throws IOException {
        Editions now = this.editions;
        return (isBuiltIn ? now.builtIn : now.shown).start(brought, tags);
    }

    /** A picture that a module has outside its jar, or null. */
    byte @Nullable [] picture(@NotNull String part, @NotNull String key) throws IOException {
        PagePart found = this.editions.shown.parts().get(part);
        return found == null ? null : found.picture(key);
    }

    /** Follows the names of scripts and styles from index.html on. */
    private static @NotNull Map<String, byte[]> filesOf(@NotNull String start) throws IOException {
        Map<String, byte[]> found = new TreeMap<>();
        Deque<String> texts = new ArrayDeque<>();
        texts.add(start);
        while (!texts.isEmpty()) {
            Matcher names = PageEdition.SCRIPT.matcher(texts.remove());
            while (names.find()) {
                String name = "/" + names.group(3);
                if (!found.containsKey(name)) {
                    byte[] content = read(name);
                    if (content == null) {
                        throw new IOException("The page has no file " + name);
                    }
                    found.put(name, content);
                    texts.add(new String(content, StandardCharsets.UTF_8));
                }
            }
        }
        return found;
    }

    /** A number for all scripts that the page can ever load. */
    private @NotNull String versionOf(@NotNull Collection<PagePart> parts) {
        Map<String, byte[]> all = new TreeMap<>(this.files);
        for (PagePart part : parts) {
            part.files().forEach((name, content) -> all.put("/" + part.name() + "/" + name, content));
        }
        CRC32C sum = new CRC32C();
        all.forEach((name, content) -> {
            sum.update(name.getBytes(StandardCharsets.UTF_8));
            sum.update(content);
        });
        return Long.toHexString(sum.getValue());
    }

    /** The file at this address, or null. */
    @Nullable PageFile find(@NotNull String path) throws IOException {
        Editions now = this.editions;
        Matcher folder = FOLDER.matcher(path);
        String name = folder.matches() ? folder.group(2) : path;
        String version = folder.matches() ? folder.group(1) : "";
        PageEdition edition = version.equals(now.builtIn.version()) ? now.builtIn : now.shown;
        boolean isFixed = version.equals(edition.version());
        byte[] content = edition.find(name.substring(1));
        if (content != null) {
            return new PageFile(name, content, isFixed);
        }
        if (!NAME.matcher(name).matches()) {
            return null;
        }
        content = this.packed.get(name);
        if (content == null) {
            byte[] plain = read(name);
            if (plain == null) {
                return null;
            }
            content = Pack.zip(plain);
            this.packed.put(name, content);
        }
        return new PageFile(name, content, isFixed);
    }

    /** A file of the page as it lies in the jar, or null. */
    static byte @Nullable [] read(@NotNull String name) throws IOException {
        try (InputStream in = PageFiles.class.getResourceAsStream("/web" + name)) {
            return in == null ? null : in.readAllBytes();
        }
    }
}
