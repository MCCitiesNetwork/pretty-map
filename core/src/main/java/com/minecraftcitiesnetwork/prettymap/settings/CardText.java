package com.minecraftcitiesnetwork.prettymap.settings;

import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import org.jetbrains.annotations.NotNull;

/**
 * What the owner of the server wants a marker to say, with places in braces for what is different in each. For modules.
 */
public record CardText(@NotNull String title, @NotNull List<String> details) {

    /** Empty when something that belongs into the title is not there. */
    public @NotNull String title(@NotNull Map<String, String> values) {
        return fill(this.title, values, UnaryOperator.identity());
    }

    /**
     * Leaves out each line in which something is not there, and each that only says again what the title says.
     *
     * @param safe what to do with values, so that marks in them do nothing
     */
    public @NotNull String details(@NotNull Map<String, String> values, @NotNull UnaryOperator<String> safe) {
        boolean isTitleShown = !title(values).isEmpty();
        StringBuilder all = new StringBuilder();
        for (String line : this.details) {
            String filled = isTitleShown && saysOnlyTheTitle(line) ? "" : fill(line, values, safe);
            if (!filled.isEmpty()) {
                all.append(all.isEmpty() ? "" : "\n").append(filled);
            }
        }
        return all.toString();
    }

    private boolean saysOnlyTheTitle(@NotNull String line) {
        int place = nextPlace(line, 0);
        if (place < 0) {
            return false;
        }
        while (place >= 0) {
            int end = line.indexOf('}', place) + 1;
            if (!hasInTitle(line, place, end)) {
                return false;
            }
            place = nextPlace(line, end);
        }
        return true;
    }

    private boolean hasInTitle(@NotNull String line, int from, int to) {
        for (int at = this.title.length() - to + from; at >= 0; at--) {
            if (this.title.regionMatches(at, line, from, to - from)) {
                return true;
            }
        }
        return false;
    }

    /** Where the next word in braces begins, or -1. Looked for by hand, as thousands of cards are written at once. */
    private static int nextPlace(@NotNull String text, int from) {
        for (int at = text.indexOf('{', from); at >= 0; at = text.indexOf('{', at + 1)) {
            int end = at + 1;
            while (end < text.length() && text.charAt(end) >= 'a' && text.charAt(end) <= 'z') {
                end++;
            }
            if (end > at + 1 && end < text.length() && text.charAt(end) == '}') {
                return at;
            }
        }
        return -1;
    }

    private static @NotNull String fill(@NotNull String text, @NotNull Map<String, String> values,
                                        @NotNull UnaryOperator<String> safe) {
        StringBuilder filled = new StringBuilder();
        int from = 0;
        for (int place = nextPlace(text, 0); place >= 0; place = nextPlace(text, from)) {
            int end = text.indexOf('}', place);
            String value = values.getOrDefault(text.substring(place + 1, end), "");
            if (value.isEmpty()) {
                return "";
            }
            filled.append(text, from, place).append(safe.apply(value));
            from = end + 1;
        }
        return filled.append(text, from, text.length()).toString();
    }
}
