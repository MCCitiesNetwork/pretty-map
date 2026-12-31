package com.minecraftcitiesnetwork.prettymap.anvil;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What stands on one side of a sign, as far as it can be seen. Players write it, so whoever shows it may only draw its letters.
 *
 * @param colour    the name of the dye
 * @param isGlowing whether it is lit and has an outline
 * @param lines     at most four, each from left to right
 */
public record SignText(@NotNull String colour, boolean isGlowing, @NotNull List<List<Run>> lines) {

    /**
     * Letters that look the same.
     *
     * @param colour red, green and blue, or -1 for that of the dye
     */
    public record Run(@NotNull String text, int colour, boolean isBold, boolean isItalic, boolean isUnderlined, boolean isStruck) {
    }

    private static final int LINES = 4;
    /** More letters fit on no sign, however narrow they are. */
    private static final int MOST_LETTERS = 64;
    /** So deep texts may lie in others. Anything deeper was made to do harm. */
    private static final int DEEPEST = 16;
    private static final int DYED = -1;
    /** Begins a style, in old texts and in what {@link #look} writes. No letter that is kept is one of these. */
    private static final char STYLE = '§';
    private static final char STYLE_END = ';';
    private static final String SIDE = "\f";
    private static final String GLOWING = "*";
    private static final String USUAL_COLOUR = "black";
    /** The colours of texts by their old letters: 0 to 9 and a to f. */
    private static final int[] COLOURS = {0x000000, 0x0000aa, 0x00aa00, 0x00aaaa, 0xaa0000, 0xaa00aa, 0xffaa00, 0xaaaaaa, 0x555555,
        0x5555ff, 0x55ff55, 0x55ffff, 0xff5555, 0xff55ff, 0xffff55, 0xffffff};
    private static final List<String> NAMES = List.of("black", "dark_blue", "dark_green", "dark_aqua", "dark_red", "dark_purple", "gold",
            "gray", "dark_gray", "blue", "green", "aqua", "red", "light_purple", "yellow", "white");
    private static final Pattern HEX = Pattern.compile("#([0-9A-Fa-f]{6})");
    private static final Pattern WRITTEN = Pattern.compile("§([lonm]*)(?:#([0-9a-f]{6}))?;([^§]*)");

    /** How letters look, and whether the game shows others in their place all the time. */
    private record Style(int colour, boolean isBold, boolean isItalic, boolean isUnderlined, boolean isStruck, boolean isHidden) {

        private static final Style PLAIN = new Style(DYED, false, false, false, false, false);

        /** With what a part of the text says of its own. */
        private @NotNull Style with(@NotNull Map<?, ?> part) {
            return new Style(colourOf(part.get("color"), this.colour), is(part, "bold", this.isBold), is(part, "italic", this.isItalic),
                    is(part, "underlined", this.isUnderlined), is(part, "strikethrough", this.isStruck), is(part, "obfuscated", this.isHidden));
        }

        private static boolean is(@NotNull Map<?, ?> part, @NotNull String name, boolean otherwise) {
            return switch (part.get(name)) {
                case Boolean is -> is;
                case Number number -> number.intValue() != 0;
                case String text -> text.equals("true");
                case null, default -> otherwise;
            };
        }

        private static int colourOf(@Nullable Object name, int otherwise) {
            if (!(name instanceof String text)) {
                return otherwise;
            }
            Matcher hex = HEX.matcher(text);
            return hex.matches() ? Integer.parseInt(hex.group(1), 16) : NAMES.contains(text) ? COLOURS[NAMES.indexOf(text)] : otherwise;
        }

        /** After one of the old letters for a style. Any that means nothing changes nothing. */
        private @NotNull Style after(int letter, @NotNull Style first) {
            int digit = Character.digit(letter, 16);
            return digit >= 0 ? new Style(COLOURS[digit], false, false, false, false, false) : switch (letter) {
                case 'k' -> new Style(this.colour, this.isBold, this.isItalic, this.isUnderlined, this.isStruck, true);
                case 'l' -> new Style(this.colour, true, this.isItalic, this.isUnderlined, this.isStruck, this.isHidden);
                case 'm' -> new Style(this.colour, this.isBold, this.isItalic, this.isUnderlined, true, this.isHidden);
                case 'n' -> new Style(this.colour, this.isBold, this.isItalic, true, this.isStruck, this.isHidden);
                case 'o' -> new Style(this.colour, this.isBold, true, this.isUnderlined, this.isStruck, this.isHidden);
                case 'r' -> first;
                default -> this;
            };
        }

        private @NotNull Run run(@NotNull String text) {
            return new Run(text, this.colour, this.isBold, this.isItalic, this.isUnderlined, this.isStruck);
        }
    }

    /** Puts the letters of a line together. */
    private static final class Line {

        private final List<Run> runs = new ArrayList<>();
        private final boolean hasBreaks;
        private int left;

        /** @param most how many letters it may have. @param hasBreaks whether it may go on below, as in displays */
        private Line(int most, boolean hasBreaks) {
            this.left = most;
            this.hasBreaks = hasBreaks;
        }

        /** @param part a text, a list of parts, or a map with a text, its style and more parts */
        private void add(@Nullable Object part, @NotNull Style around, int depth) {
            if (depth > DEEPEST || this.left <= 0) {
                return;
            }
            switch (part) {
                case Map<?, ?> facts -> {
                    // Lists in chunks hold one kind of thing, so a mere text among maps is wrapped like this
                    if (facts.size() == 1 && facts.containsKey("")) {
                        add(facts.get(""), around, depth + 1);
                        return;
                    }
                    Style own = around.with(facts);
                    // What only the language of a player or their keys would tell stays out
                    add(facts.containsKey("text") ? facts.get("text") : facts.get("fallback"), own, depth + 1);
                    if (facts.get("extra") instanceof List<?> more) {
                        more.forEach(one -> add(one, own, depth + 1));
                    }
                }
                case List<?> all -> {
                    // The others go by the style of the first
                    Style first = !all.isEmpty() && all.getFirst() instanceof Map<?, ?> facts ? around.with(facts) : around;
                    for (int i = 0; i < all.size(); i++) {
                        add(all.get(i), i == 0 ? around : first, depth + 1);
                    }
                }
                case String text -> letters(text, around);
                case Number number -> letters(number.toString(), around);
                case Boolean is -> letters(is.toString(), around);
                case null, default -> {
                }
            }
        }

        private void letters(@NotNull String text, @NotNull Style first) {
            Style style = first;
            StringBuilder same = new StringBuilder();
            for (int i = 0; i < text.length() && this.left > 0;) {
                int letter = text.codePointAt(i);
                i += Character.charCount(letter);
                if (letter == STYLE) {
                    if (i < text.length()) {
                        close(same, style);
                        style = style.after(Character.toLowerCase(text.charAt(i++)), first);
                    }
                } else if (letter == '\n' && this.hasBreaks || !Character.isISOControl(letter) && Character.isDefined(letter) && Character.getType(letter) != Character.SURROGATE) {
                    // What the game keeps scrambled nobody should read here
                    same.appendCodePoint(style.isHidden ? ' ' : letter);
                    this.left--;
                }
            }
            close(same, style);
        }

        private void close(@NotNull StringBuilder same, @NotNull Style style) {
            if (same.isEmpty()) {
                return;
            }
            Run run = style.run(same.toString());
            same.setLength(0);
            Run last = this.runs.isEmpty() ? null : this.runs.getLast();
            if (last != null && last.equals(style.run(last.text))) {
                this.runs.set(this.runs.size() - 1, style.run(last.text + run.text));
            } else {
                this.runs.add(run);
            }
        }

        private @NotNull List<Run> all() {
            boolean isBlank = this.runs.stream().allMatch(run -> run.text.isBlank() && !run.isUnderlined && !run.isStruck);
            return isBlank ? List.of() : List.copyOf(this.runs);
        }
    }

    /**
     * Null when there is nothing to read.
     *
     * @param lines each as {@link Line#add} takes it, so as chunks have it or as {@link #tree} makes it out of JSON
     */
    public static @Nullable SignText of(@Nullable String colour, boolean isGlowing, @NotNull List<?> lines) {
        List<List<Run>> all = new ArrayList<>();
        for (Object one : lines.subList(0, Math.min(lines.size(), LINES))) {
            Line line = new Line(MOST_LETTERS, false);
            line.add(one, Style.PLAIN, 0);
            all.add(line.all());
        }
        while (!all.isEmpty() && all.getLast().isEmpty()) {
            all.removeLast();
        }
        return all.isEmpty() ? null : new SignText(BannerPattern.isColour(colour) ? colour : USUAL_COLOUR, isGlowing, List.copyOf(all));
    }

    /** A text that may have several lines, each of which ends with a break. @param text as {@link Line#add} takes it */
    static @NotNull List<Run> runs(@Nullable Object text, int most) {
        Line line = new Line(most, true);
        line.add(text, Style.PLAIN, 0);
        return List.copyOf(line.runs);
    }

    /** One side as chunks have it since Minecraft 1.20. @param isJson whether lines are JSON, as they were before 1.21.5 */
    static @Nullable SignText read(@Nullable Object saved, boolean isJson) {
        if (!(saved instanceof Map<?, ?> facts) || !(facts.get("messages") instanceof List<?> lines)) {
            return null;
        }
        return of(facts.get("color") instanceof String colour ? colour : null, isOn(facts.get("has_glowing_text")),
                isJson ? lines.stream().map(SignText::parse).toList() : lines);
    }

    /** The only side that signs had before that. */
    static @Nullable SignText readOld(@NotNull Map<String, Object> facts) {
        List<Object> lines = new ArrayList<>();
        for (int i = 1; i <= LINES; i++) {
            lines.add(parse(facts.get("Text" + i)));
        }
        return of(facts.get("Color") instanceof String colour ? colour : null, isOn(facts.get("GlowingText")), lines);
    }

    private static boolean isOn(@Nullable Object flag) {
        return flag instanceof Number number && number.intValue() != 0;
    }

    static @NotNull Object parse(@Nullable Object json) {
        String text = json == null ? "" : json.toString();
        try {
            return tree(JsonParser.parseString(text));
        } catch (JsonParseException | StackOverflowError ex) {
            // Very old signs have the bare text
            return text;
        }
    }

    /** JSON as chunks would have it. */
    public static @NotNull Object tree(@NotNull JsonElement json) {
        return switch (json) {
            case JsonObject object -> {
                Map<String, Object> all = new LinkedHashMap<>();
                object.entrySet().forEach(one -> all.put(one.getKey(), tree(one.getValue())));
                yield all;
            }
            case JsonArray array -> array.asList().stream().map(SignText::tree).toList();
            default -> json.isJsonNull() ? "" : json.getAsJsonPrimitive().isBoolean() ? (Object) json.getAsBoolean() : json.getAsString();
        };
    }

    /** What a {@link BlockDetail} says of a sign, or null when nothing stands on it. */
    public static @Nullable String look(@Nullable SignText front, @Nullable SignText back) {
        return front == null && back == null ? null
                : BlockDetail.SIGN + (front == null ? "" : front.written()) + (back == null ? "" : SIDE + back.written());
    }

    private @NotNull String written() {
        StringBuilder out = new StringBuilder(this.colour).append(this.isGlowing ? GLOWING : "");
        for (List<Run> line : this.lines) {
            out.append('\n');
            out.append(written(line));
        }
        // Most lines have a single style, the usual one
        return out.toString().replace("\n§;", "\n");
    }

    static @NotNull String written(@NotNull List<Run> line) {
        StringBuilder out = new StringBuilder();
        for (Run run : line) {
            out.append(STYLE).append(run.isBold ? "l" : "").append(run.isItalic ? "o" : "").append(run.isUnderlined ? "n" : "")
                    .append(run.isStruck ? "m" : "").append(run.colour == DYED ? "" : String.format("#%06x", run.colour))
                    .append(STYLE_END).append(run.text);
        }
        return out.toString();
    }

    /** What {@link #written} wrote. */
    static @NotNull List<Run> readRuns(@NotNull String written) {
        List<Run> runs = new ArrayList<>();
        Matcher run = WRITTEN.matcher(written);
        while (run.find()) {
            String style = run.group(1);
            runs.add(new Run(run.group(3), run.group(2) == null ? DYED : Integer.parseInt(run.group(2), 16), style.contains("l"),
                    style.contains("o"), style.contains("n"), style.contains("m")));
        }
        return List.copyOf(runs);
    }

    /** The front and the back in a text that {@link #look} made. Null for a side without any. */
    public static @Nullable SignText @NotNull [] sides(@NotNull String look) {
        String[] parts = look.substring(BlockDetail.SIGN.length()).split(SIDE, 2);
        return new SignText[] {side(parts[0]), parts.length < 2 ? null : side(parts[1])};
    }

    private static @Nullable SignText side(@NotNull String written) {
        String[] parts = written.split("\n", -1);
        if (parts.length < 2) {
            return null;
        }
        List<List<Run>> lines = new ArrayList<>();
        for (int i = 1; i < parts.length; i++) {
            lines.add(readRuns(parts[i].isEmpty() || parts[i].charAt(0) == STYLE ? parts[i] : "§;" + parts[i]));
        }
        boolean isGlowing = parts[0].endsWith(GLOWING);
        return new SignText(isGlowing ? parts[0].substring(0, parts[0].length() - 1) : parts[0], isGlowing, List.copyOf(lines));
    }
}
