package com.minecraftcitiesnetwork.prettymap.web;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.minecraftcitiesnetwork.prettymap.store.Pack;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collection;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.CRC32C;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** The page as visitors get it: its own files, what modules added, and what the owner of the server wrote. Never changes. */
final class PageEdition {

    static final String INDEX = "index.html";
    /** What the owner adds without changing a file of ours. */
    static final String EXTRA_HTML = "extra.html";
    static final String EXTRA_SCRIPT = "extra.js";
    /** How index.html and the scripts name a script. */
    static final Pattern SCRIPT = Pattern.compile("(['\"])((?:\\./)?)([a-z0-9-]+\\.(?:js|css))\\1");
    /** How HTML may name any file. */
    private static final Pattern FILE = Pattern.compile("(['\"])((?:\\./)?)([a-z0-9_-]+(?:[./][a-z0-9_-]+){1,12})\\1");
    private static final Pattern PICTURE = Pattern.compile("(url\\(\\s*['\"]?)([^'\")\\s]+)");
    private static final Pattern ELSEWHERE = Pattern.compile("[a-zA-Z][a-zA-Z0-9+.-]*:.*|[/#].*");

    /** Where index.html takes what the server knows already. */
    private static final String KNOWN = "const known = null;";
    private static final String TITLE = "<title>Map</title>";
    private static final String ICON = "<link rel=\"icon\" href=\"data:,\">";
    /** And where it takes files, at its end, so that nothing else has to wait for them. */
    private static final String FILES = "const files = {};";
    /** Where index.html tells chats what to show of a link. */
    private static final String TAGS = "<!-- what chats show -->\n";
    /** Where index.html loads the styles and the scripts of modules. */
    private static final String OWN_STYLE = "<style id=\"own\"></style>";
    private static final String STYLES = "<!-- styles of modules -->\n";
    private static final String SCRIPTS = "<!-- scripts of modules -->\n";
    /** And what the owner added. Their HTML comes last, so that nothing they forget to close swallows anything of ours. */
    private static final String OWN_SCRIPT = "<!-- extra.js of the owner -->\n";
    private static final String OWN_HTML = "<!-- extra.html of the owner -->\n";
    private static final String[] PLACES = {KNOWN, FILES, TAGS, STYLES, OWN_STYLE, SCRIPTS, OWN_SCRIPT, OWN_HTML, TITLE, ICON};
    /** What index.html needs only while there are files of the owner. A copy of it may lack that. */
    private static final Pattern ONLY_OWN = Pattern.compile("[ \\t]*// <own files>\\n.*?// </own files>\\n", Pattern.DOTALL);
    private static final String OWN_FILES = "const ownFiles = null;";

    /** The last answer, and what it was made of. */
    private record Start(@NotNull MapServer.Known known, @NotNull String tags, @NotNull PageFiles.PageFile file) {

        private boolean isOf(@NotNull MapServer.Known other, @NotNull String tags) {
            return this.tags.equals(tags) && this.known.about().equals(other.about()) && this.known.card().equals(other.card())
                    && this.known.files().keySet().equals(other.files().keySet())
                    && this.known.files().entrySet().stream().allMatch(file -> Arrays.equals(file.getValue(), other.files().get(file.getKey())));
        }
    }

    private final Map<String, PagePart> parts;
    private final Map<String, OwnFile> own;
    private final String version;
    /** index.html, without what the server knows. */
    private final String start;
    private final Map<String, byte[]> packed = new ConcurrentHashMap<>();
    private volatile Start last;

    private PageEdition(@NotNull Map<String, PagePart> parts, @NotNull Map<String, OwnFile> own, @NotNull String version, @NotNull String start) {
        this.parts = parts;
        this.own = own;
        this.version = version;
        this.start = start;
    }

    /** The page as it is without the owner's files. */
    static @NotNull PageEdition builtIn(@NotNull String index, @NotNull Map<String, PagePart> parts, @NotNull String version) {
        return new PageEdition(parts, Map.of(), version, withoutExtras(
                started(ONLY_OWN.matcher(index).replaceAll(""), parts, Map.of(), "page/" + version + "/")));
    }

    /** The same for somebody who wants to compare, while others see another one. */
    @NotNull PageEdition besides(@NotNull String index, @NotNull PageEdition other) {
        return new PageEdition(this.parts, Map.of(), this.version, withoutExtras(started(index, this.parts, Map.of(), "page/" + this.version + "/"))
                .replace(OWN_FILES, about(Map.of(), other.version)));
    }

    /**
     * This one with files of the owner.
     *
     * @param own the files that can be used, at least one
     */
    @NotNull PageEdition with(@NotNull String index, @NotNull Map<String, OwnFile> own) {
        CRC32C sum = new CRC32C();
        sum.update(this.version.getBytes(StandardCharsets.UTF_8));
        own.forEach((name, file) -> {
            sum.update((name + " " + file.content().length + "\n").getBytes(StandardCharsets.UTF_8));
            sum.update(file.content());
        });
        String version = Long.toHexString(sum.getValue());
        String folder = "page/" + version + "/";
        OwnFile page = own.get(INDEX);
        String start = started(page == null ? index : textOf(page.content()), this.parts, own, folder);
        if (own.containsKey(OwnFiles.STYLE)) {
            start = start.replace(OWN_STYLE, "<link rel=\"stylesheet\" href=\"" + folder + OwnFiles.STYLE + "\">\n" + OWN_STYLE);
        }
        String script = !own.containsKey(EXTRA_SCRIPT) ? ""
                : "<script type=\"module\" data-cfasync=\"false\" src=\"" + folder + EXTRA_SCRIPT + "\"></script>\n";
        OwnFile html = own.get(EXTRA_HTML);
        String extra = html == null ? "" : inFolder(textOf(html.content()), own, folder) + "\n";
        // Their HTML last: whatever stands in there is not ours to replace
        start = start.replace(OWN_SCRIPT, script).replace(OWN_FILES, about(own, version)).replace(OWN_HTML, extra);
        return new PageEdition(this.parts, own, version, start);
    }

    private static @NotNull String withoutExtras(@NotNull String start) {
        return start.replace(OWN_SCRIPT, "").replace(OWN_HTML, "");
    }

    private static @NotNull String started(@NotNull String index, @NotNull Map<String, PagePart> parts, @NotNull Map<String, OwnFile> own,
                                           @NotNull String folder) {
        StringBuilder styles = new StringBuilder();
        StringBuilder scripts = new StringBuilder();
        for (PagePart part : parts.values()) {
            String home = folder + part.name() + "/";
            part.files().keySet().stream().filter(file -> file.endsWith(".js"))
                    .forEach(file -> styles.append("<link rel=\"modulepreload\" href=\"").append(home).append(file).append("\">\n"));
            styles.append("<link rel=\"stylesheet\" href=\"").append(home).append(part.style()).append("\">\n");
            scripts.append("<script type=\"module\" data-cfasync=\"false\" src=\"").append(home).append(part.script()).append("\"></script>\n");
        }
        return inFolder(index, own, folder).replace(STYLES, styles).replace(SCRIPTS, scripts);
    }

    /** Gives all files addresses with the version, so that browsers may keep them for good. */
    private static @NotNull String inFolder(@NotNull String html, @NotNull Map<String, OwnFile> own, @NotNull String folder) {
        String scripts = SCRIPT.matcher(html).replaceAll("$1$2" + folder + "$3$1");
        return own.isEmpty() ? scripts : FILE.matcher(scripts).replaceAll(name -> Matcher.quoteReplacement(!own.containsKey(name.group(3)) ? name.group()
                : name.group(1) + name.group(2) + folder + name.group(3) + name.group(1)));
    }

    /** What index.html tells people when the map does not start, and which version others see. */
    private static @NotNull String about(@NotNull Map<String, OwnFile> own, @NotNull String version) {
        JsonObject about = new JsonObject();
        about.add("names", new Gson().toJsonTree(own.keySet()));
        about.addProperty("version", version);
        return "const ownFiles = " + about + ";";
    }

    /** A text file as it would be without what some editors do to it. */
    static @NotNull String textOf(byte @NotNull [] content) {
        String text = new String(content, StandardCharsets.UTF_8).replace("\r\n", "\n");
        return text.startsWith("\uFEFF") ? text.substring(1) : text;
    }

    /** A line that the server has to find in index.html and that is not there, or null. */
    static @Nullable String missingPlace(@NotNull String index) {
        for (String place : PLACES) {
            if (!index.contains(place)) {
                return place.strip();
            }
        }
        return null;
    }

    /** Another one whenever any file is another one. */
    @NotNull String version() {
        return this.version;
    }

    @NotNull Map<String, PagePart> parts() {
        return this.parts;
    }

    @NotNull Collection<String> ownNames() {
        return this.own.keySet();
    }

    /** index.html with this in it. */
    @NotNull PageFiles.PageFile start(@NotNull MapServer.Known brought, @NotNull String tags) throws IOException {
        Start now = this.last;
        if (now == null || !now.isOf(brought, tags)) {
            JsonObject files = new JsonObject();
            brought.files().forEach((address, file) -> files.addProperty(address, Base64.getEncoder().encodeToString(file)));
            // Names of worlds may hold anything, but nothing may end the script
            String page = withCard(this.start, brought.card(), tags).replace(KNOWN, "const known = " + brought.about().replace("<", "\\u003c") + ";")
                    .replace(FILES, "const files = " + files.toString().replace("<", "\\u003c") + ";");
            now = new Start(brought, tags, new PageFiles.PageFile(PageFiles.START, Pack.zip(page.getBytes(StandardCharsets.UTF_8)), false));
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
        return page.replace(TITLE, head).replace(TAGS, tags).replace(OWN_STYLE, OWN_STYLE.replace("><", ">" + card.style() + "<")).replace(ICON, card.hasIcon()
                ? "<link rel=\"icon\" href=\"" + MapServer.ICON_OF_SERVER + "\">" : ICON);
    }

    private static @NotNull String escape(@NotNull String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;");
    }

    /** A file of a module or of the owner, or null for all others. */
    byte @Nullable [] find(@NotNull String name) throws IOException {
        OwnFile file = this.own.get(name);
        if (file == null) {
            int slash = name.indexOf('/');
            PagePart part = slash < 0 ? null : this.parts.get(name.substring(0, slash));
            return part == null ? null : part.packed(name.substring(slash + 1));
        }
        byte[] content = this.packed.get(name);
        if (content == null) {
            content = Pack.zip(name.equals(OwnFiles.STYLE) ? styleInFolder(file) : file.content());
            this.packed.put(name, content);
        }
        return content;
    }

    /** A small style stands in index.html and names pictures from there. A large one lies two folders further down. */
    private byte @NotNull [] styleInFolder(@NotNull OwnFile style) {
        return PICTURE.matcher(textOf(style.content())).replaceAll(found -> Matcher.quoteReplacement(found.group(1)
                + (ELSEWHERE.matcher(found.group(2)).matches() || this.own.containsKey(found.group(2)) ? "" : "../../") + found.group(2)))
                .getBytes(StandardCharsets.UTF_8);
    }

    static @NotNull Map<String, PagePart> byName(@NotNull Collection<PagePart> shown) {
        Map<String, PagePart> parts = new TreeMap<>();
        shown.forEach(part -> parts.put(part.name(), part));
        return parts;
    }
}
