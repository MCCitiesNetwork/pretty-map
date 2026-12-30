package com.minecraftcitiesnetwork.prettymap.web;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Which files of the owner the page can use. A mistake that shows here must not reach visitors, so the page then goes on with
 * its own file, and the owner hears why.
 */
final class PageChoice {

    private final Map<String, OwnFile> own;
    /** Finds a file of the page or of a module by its name, and null for one that is not there. */
    private final Function<String, byte @Nullable []> originals;
    private final Map<String, OwnFile> used = new TreeMap<>();
    private final List<String> problems = new ArrayList<>();

    PageChoice(@NotNull OwnFiles own, @NotNull Function<String, byte @Nullable []> originals) {
        this.own = own.files();
        this.originals = originals;
        this.problems.addAll(own.problems());
        this.used.putAll(this.own);
        // These may need each other: a script calls what another one has, and looks for what stands in index.html
        List<String> together = new ArrayList<>();
        String wrong = null;
        for (Map.Entry<String, OwnFile> file : this.own.entrySet()) {
            String name = file.getKey();
            byte[] original = originals.apply(name);
            if (original == null) {
                continue;
            }
            boolean isTogether = name.equals(PageEdition.INDEX) || name.endsWith(".js");
            if (isTogether) {
                together.add(name);
            }
            String why = whyNot(name, file.getValue(), original);
            if (why != null) {
                leaveOut(name, why);
                wrong = isTogether && wrong == null ? name : wrong;
            }
        }
        if (wrong != null) {
            for (String name : together) {
                if (this.used.containsKey(name)) {
                    leaveOut(name, "It waits until " + wrong + " is right, as scripts and index.html may need each other.");
                }
            }
        }
        OwnFile extra = this.used.get(PageEdition.EXTRA_SCRIPT);
        String why = extra == null ? null : whatIsMissing(PageEdition.EXTRA_SCRIPT, extra, new HashSet<>());
        if (why != null) {
            leaveOut(PageEdition.EXTRA_SCRIPT, why);
        }
    }

    @NotNull Map<String, OwnFile> used() {
        return this.used;
    }

    @NotNull List<String> problems() {
        return this.problems;
    }

    private void leaveOut(@NotNull String name, @NotNull String why) {
        this.used.remove(name);
        this.problems.add("settings/" + OwnFiles.FOLDER + "/" + name + " is not used. " + why);
    }

    private @Nullable String whyNot(@NotNull String name, @NotNull OwnFile file, byte @NotNull [] original) {
        if (file.origin() != null && !file.origin().hash().equals(Origin.hashOf(original))) {
            return "It was made from the one of version " + file.origin().version() + ", and there is a newer one now. Rename yours, use /prettymap page "
                    + name + ", and make your changes again in the new file.";
        }
        if (name.equals(PageEdition.INDEX)) {
            String page = PageEdition.textOf(file.content());
            String place = PageEdition.missingPlace(page);
            if (place != null) {
                return "It lacks the line " + place + ", where the server fills something in.";
            }
            Matcher names = PageEdition.SCRIPT.matcher(page);
            while (names.find()) {
                if (find(names.group(3)) == null) {
                    return "It loads " + names.group(3) + ", which is not there.";
                }
            }
        }
        return whatIsMissing(name, file, new HashSet<>());
    }

    private byte @Nullable [] find(@NotNull String name) {
        OwnFile file = this.used.get(name);
        return file == null ? this.originals.apply(name) : file.content();
    }

    /** What a script loads at once and nobody has, also through other scripts. Browsers then run none of them. */
    private @Nullable String whatIsMissing(@NotNull String name, @NotNull OwnFile file, @NotNull Set<String> seen) {
        if (!seen.add(name)) {
            return null;
        }
        for (OwnFile.Load load : file.loads()) {
            byte[] content = find(load.file());
            if (content == null) {
                return name + " loads " + load.file() + ", which is not there.";
            }
            String text = new String(content, StandardCharsets.UTF_8);
            // Browsers make a script out of other files themselves
            for (String wanted : load.file().endsWith(".js") ? load.names() : List.<String>of()) {
                // It may give out a name in many ways, but never without writing it down, unless it hands on all of another one
                if (!text.contains("export *") && !Pattern.compile("(?<![\\w$])" + Pattern.quote(wanted) + "(?![\\w$])").matcher(text).find()) {
                    return name + " takes " + wanted + " from " + load.file() + ", which has nothing of that name.";
                }
            }
            OwnFile next = this.used.get(load.file());
            String why = next == null ? null : whatIsMissing(load.file(), next, seen);
            if (why != null) {
                return why;
            }
        }
        return null;
    }
}
