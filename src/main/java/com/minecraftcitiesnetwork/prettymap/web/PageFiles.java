package com.minecraftcitiesnetwork.prettymap.web;

import com.google.gson.JsonObject;
import com.minecraftcitiesnetwork.prettymap.store.Pack;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Base64;
import java.util.Collection;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.CRC32C;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The files of the page, packed once. Browsers may keep its scripts for good, as index.html names them by a folder that
 * is another one as soon as any of them is different. In there they find each other as they do without it. What modules
 * add lies there too, in a folder for each {@link PagePart}.
 */
final class PageFiles {

    static final String START = "/index.html";
    private static final Pattern NAME = Pattern.compile("/[a-z0-9-]+(\\.[a-z0-9-]+)*\\.(js|css|html|woff2|png|webp|svg)");
    private static final Pattern FOLDER = Pattern.compile("/page/([0-9a-f]{1,8})(/.+)");
    /** How index.html and the scripts name a script. */
    private static final Pattern SCRIPT = Pattern.compile("(['\"])(?:\\./)?([a-z0-9-]+\\.(?:js|css))\\1");

    /** @param isFixed whether nothing else will ever have the same address */
    record PageFile(@NotNull String name, byte @NotNull [] packed, boolean isFixed) {
    }

    /**
     * The page with what modules added to it.
     *
     * @param version another one whenever any script is another one
     * @param start   index.html, without what the server knows
     */
    private record Edition(@NotNull Map<String, PagePart> parts, @NotNull String version, @NotNull String start) {
    }

    private record Start(@NotNull Edition edition, @NotNull String known, @NotNull PageFile file) {
    }

    /** Where index.html takes what the server knows already. */
    private static final String KNOWN = "const known = null;";
    private static final String TITLE = "<title>Map</title>";
    private static final String ICON = "<link rel=\"icon\" href=\"data:,\">";
    /** And where it takes files, at its end, so that nothing else has to wait for them. */
    private static final String FILES = "const files = {};";
    /** Where index.html tells chats what to show of a link. */
    private static final String TAGS = "<!-- what chats show -->";
    /** Where index.html loads the styles and the scripts of modules. */
    private static final String OWN_STYLE = "<style id=\"own\"></style>";
    private static final String STYLES = "<!-- styles of modules -->";
    private static final String SCRIPTS = "<!-- scripts of modules -->";

    /** index.html as it lies in the jar. */
    private final String plain;
    private volatile Edition edition;
    private volatile Start last;
    private final Map<String, byte[]> packed = new ConcurrentHashMap<>();

    PageFiles() throws IOException {
        this.plain = new String(read(START), StandardCharsets.UTF_8);
        for (String place : new String[] {KNOWN, FILES, TAGS, STYLES, OWN_STYLE, SCRIPTS, TITLE, ICON}) {
            if (!this.plain.contains(place)) {
                throw new IOException("index.html has no place for " + place);
            }
        }
        show(List.of());
    }

    /** From now on the page has these parts of modules. */
    void show(@NotNull Collection<PagePart> shown) throws IOException {
        Map<String, PagePart> parts = new TreeMap<>();
        shown.forEach(part -> parts.put(part.name(), part));
        String version = versionOf(this.plain, parts.values());
        String folder = "page/" + version + "/";
        StringBuilder styles = new StringBuilder();
        StringBuilder scripts = new StringBuilder();
        for (PagePart part : parts.values()) {
            String own = folder + part.name() + "/";
            part.files().keySet().stream().filter(file -> file.endsWith(".js"))
                    .forEach(file -> styles.append("<link rel=\"modulepreload\" href=\"").append(own).append(file).append("\">\n"));
            styles.append("<link rel=\"stylesheet\" href=\"").append(own).append(part.style()).append("\">\n");
            scripts.append("<script type=\"module\" data-cfasync=\"false\" src=\"").append(own).append(part.script()).append("\"></script>\n");
        }
        this.edition = new Edition(parts, version, SCRIPT.matcher(this.plain).replaceAll("$1" + folder + "$2$1")
                .replace(STYLES + "\n", styles).replace(SCRIPTS + "\n", scripts));
    }

    /** Another one whenever any script is another one. */
    @NotNull String version() {
        return this.edition.version;
    }

    /**
     * index.html with this in it.
     *
     * @param tags what chats show of the address, as HTML
     */
    @NotNull PageFile start(@NotNull MapServer.Known brought, @NotNull String tags) throws IOException {
        Edition edition = this.edition;
        JsonObject files = new JsonObject();
        brought.files().forEach((address, file) -> files.addProperty(address, Base64.getEncoder().encodeToString(file)));
        String known = brought.about() + files + brought.card() + tags;
        Start now = this.last;
        if (now == null || now.edition != edition || !now.known.equals(known)) {
            // Names of worlds may hold anything, but nothing may end the script
            String page = withCard(edition.start, brought.card(), tags).replace(KNOWN, "const known = " + brought.about().replace("<", "\\u003c") + ";")
                    .replace(FILES, "const files = " + files.toString().replace("<", "\\u003c") + ";");
            now = new Start(edition, known, new PageFile(START, Pack.zip(page.getBytes(StandardCharsets.UTF_8)), false));
            this.last = now;
        }
        return now.file;
    }

    private static @NotNull String withCard(@NotNull String page, @NotNull MapServer.Card card, @NotNull String tags) {
        String title = escape(card.title());
        String head = "<title>" + title + "</title>";
        if (tags.isEmpty()) {
            head += "\n<meta property=\"og:title\" content=\"" + title + "\">";
        }
        if (tags.isEmpty() && card.hasPreview() && !card.link().isEmpty()) {
            // Chats want the whole address of a picture
            head += "\n<meta property=\"og:image\" content=\"" + escape(card.link().replaceFirst("[?#].*", "").replaceFirst("/+$", "")) + "/" + MapServer.PREVIEW
                    + "\">\n<meta name=\"twitter:card\" content=\"summary_large_image\">";
        }
        return page.replace(TITLE, head).replace(TAGS + "\n", tags).replace(OWN_STYLE, OWN_STYLE.replace("><", ">" + card.style() + "<")).replace(ICON, card.hasIcon()
                ? "<link rel=\"icon\" href=\"" + MapServer.ICON_OF_SERVER + "\">" : ICON);
    }

    private static @NotNull String escape(@NotNull String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;");
    }

    /** A picture that a module has outside its jar, or null. */
    byte @Nullable [] picture(@NotNull String part, @NotNull String key) throws IOException {
        PagePart found = this.edition.parts.get(part);
        return found == null ? null : found.picture(key);
    }

    /** A number for all scripts that the page can ever load, found by following their names. */
    private static @NotNull String versionOf(@NotNull String start, @NotNull Collection<PagePart> parts) throws IOException {
        Map<String, byte[]> found = new TreeMap<>();
        Deque<String> texts = new ArrayDeque<>();
        texts.add(start);
        while (!texts.isEmpty()) {
            Matcher names = SCRIPT.matcher(texts.remove());
            while (names.find()) {
                String name = "/" + names.group(2);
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
        for (PagePart part : parts) {
            part.files().forEach((name, content) -> found.put("/" + part.name() + "/" + name, content));
        }
        CRC32C sum = new CRC32C();
        found.forEach((name, content) -> {
            sum.update(name.getBytes(StandardCharsets.UTF_8));
            sum.update(content);
        });
        return Long.toHexString(sum.getValue());
    }

    /** The file at this address, or null. */
    @Nullable PageFile find(@NotNull String path) throws IOException {
        Edition edition = this.edition;
        Matcher folder = FOLDER.matcher(path);
        String name = folder.matches() ? folder.group(2) : path;
        boolean isFixed = folder.matches() && folder.group(1).equals(edition.version);
        int slash = name.indexOf('/', 1);
        PagePart part = slash < 0 ? null : edition.parts.get(name.substring(1, slash));
        if (part != null) {
            byte[] own = part.packed(name.substring(slash + 1));
            return own == null ? null : new PageFile(name, own, isFixed);
        }
        if (!NAME.matcher(name).matches()) {
            return null;
        }
        byte[] content = this.packed.get(name);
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
