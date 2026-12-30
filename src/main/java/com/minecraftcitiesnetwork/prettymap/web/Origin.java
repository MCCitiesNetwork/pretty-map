package com.minecraftcitiesnetwork.prettymap.web;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Which file of the page an owner's copy was made from. The first line of the copy says it, so that nobody has to remember.
 *
 * @param version of PrettyMap, for people
 * @param hash    another one whenever that file is another one
 */
record Origin(@NotNull String version, @NotNull String hash) {

    private static final Pattern MARK = Pattern.compile("\\uFEFF?\\s*(?:/\\*|<!--) Made from \\S+ of PrettyMap ([^\\s,]+), ([0-9a-f]{12})\\.[^\\n]*");
    /** The line is never longer, so there is no need to look any further. */
    private static final int LONGEST = 400;
    private static final int LETTERS = 12;

    static @NotNull String hashOf(byte @NotNull [] original) {
        // The same file may lie in another jar with other ends of lines
        byte[] lines = new String(original, StandardCharsets.ISO_8859_1).replace("\r\n", "\n").getBytes(StandardCharsets.ISO_8859_1);
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(lines)).substring(0, LETTERS);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Every Java has it", ex);
        }
    }

    /** The file with a first line that says where it is from. Pictures stay as they are, except for simple SVG files. */
    static byte @NotNull [] mark(@NotNull String name, byte @NotNull [] original, @NotNull String version) {
        boolean isMarkup = name.endsWith(".html") || name.endsWith(".svg");
        // Nothing may stand before that
        boolean isDeclared = new String(original, 0, Math.min(original.length, LONGEST), StandardCharsets.UTF_8).contains("<?xml");
        if (isDeclared || !isMarkup && !name.endsWith(".js") && !name.endsWith(".css")) {
            return original;
        }
        String said = "Made from " + name + " of PrettyMap " + version + ", " + hashOf(original)
                + ". Leave this line here: by it the map knows when an update has another one";
        byte[] line = ((isMarkup ? "<!-- " + said + " -->" : "/* " + said + " */") + "\n").getBytes(StandardCharsets.UTF_8);
        byte[] copy = Arrays.copyOf(line, line.length + original.length);
        System.arraycopy(original, 0, copy, line.length, original.length);
        return copy;
    }

    /** Null when the file does not say. */
    static @Nullable Origin of(byte @NotNull [] copy) {
        Matcher mark = MARK.matcher(new String(copy, 0, Math.min(copy.length, LONGEST), StandardCharsets.UTF_8));
        return mark.lookingAt() ? new Origin(mark.group(1), mark.group(2)) : null;
    }
}
