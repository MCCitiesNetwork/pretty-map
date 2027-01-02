package com.minecraftcitiesnetwork.prettymap.web;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A file that the owner of the server has written for the page.
 *
 * @param origin what it is a copy of, or null when it does not say
 * @param loads  what it loads at once if it is a script. Without all of that a browser runs none of it
 */
record OwnFile(byte @NotNull [] content, @Nullable Origin origin, @NotNull List<Load> loads) {

    /**
     * @param file  its name from the folder of the page
     * @param names what the script takes from it
     */
    record Load(@NotNull String file, @NotNull List<String> names) {
    }

    /** Only what stands at the beginning of a line, so what this leaves out is not checked, but no text or note is taken for one. */
    private static final Pattern IMPORT = Pattern.compile(
            "^[ \\t]*(?:import\\s*|(?:import|export)\\b([^'\";()=]*)\\bfrom\\s*)(['\"])(\\.{1,2}/[^'\"?#\\n]+)[^'\"\\n]*\\2", Pattern.MULTILINE);
    private static final Pattern NOTE = Pattern.compile("/\\*.*?\\*/", Pattern.DOTALL);

    static @NotNull OwnFile of(@NotNull String name, byte @NotNull [] content) {
        return new OwnFile(content, Origin.of(content), name.endsWith(".js") ? loadsOf(name, content) : List.of());
    }

    private static @NotNull List<Load> loadsOf(@NotNull String name, byte @NotNull [] content) {
        List<Load> loads = new ArrayList<>();
        Matcher found = IMPORT.matcher(NOTE.matcher(new String(content, StandardCharsets.UTF_8)).replaceAll(""));
        while (found.find()) {
            String file = from(name, found.group(3));
            if (file != null) {
                loads.add(new Load(file, found.group(1) == null ? List.of() : namesIn(found.group(1))));
            }
        }
        return List.copyOf(loads);
    }

    /** The names between import and from: {@code a, { b, c as d }}. Not {@code * as e}, which takes whatever there is. */
    private static @NotNull List<String> namesIn(@NotNull String wanted) {
        List<String> names = new ArrayList<>();
        int open = wanted.indexOf('{');
        String first = (open < 0 ? wanted : wanted.substring(0, open)).replace(",", "").strip();
        if (!first.isEmpty() && !first.startsWith("*")) {
            names.add("default");
        }
        if (open >= 0) {
            for (String part : wanted.substring(open + 1).replace("}", "").split(",")) {
                String name = part.strip().split("\\s+")[0];
                if (!name.isEmpty()) {
                    names.add(name);
                }
            }
        }
        return List.copyOf(names);
    }

    /** The name of what a script calls {@code ../a.js}, or null when that lies outside the folder. */
    private static @Nullable String from(@NotNull String name, @NotNull String path) {
        Deque<String> folders = new ArrayDeque<>(List.of(name.split("/")));
        folders.removeLast();
        for (String part : path.split("/")) {
            if (part.equals("..")) {
                if (folders.pollLast() == null) {
                    return null;
                }
            } else if (!part.equals(".")) {
                folders.addLast(part);
            }
        }
        return String.join("/", folders);
    }
}
