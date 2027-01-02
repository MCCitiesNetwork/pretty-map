package com.minecraftcitiesnetwork.prettymap.web;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;

/** What stands behind the question mark of an address, for {@link WebApi}. Whatever is wrong ends in a {@link Refusal}. */
final class Question {

    private static final int LONGEST = 2000;
    private static final Pattern NUMBER = Pattern.compile("-?\\d{1,8}(\\.\\d{1,9})?");
    private static final Pattern COUNT = Pattern.compile("\\d{1,8}");
    /** No world of the game is larger. */
    private static final int FARTHEST = 30_000_000;

    private final Map<String, String> values = new HashMap<>();

    /** The answer is an error, and this is what it says. */
    static final class Refusal extends RuntimeException {

        private static final long serialVersionUID = 1;

        private final int status;

        Refusal(int status, @NotNull String message) {
            super(message, null, false, false);
            this.status = status;
        }

        int status() {
            return this.status;
        }
    }

    /** @param names what may be asked for, so that a slip of the pen does not go unnoticed */
    Question(@NotNull String query, @NotNull String... names) {
        if (query.length() > LONGEST) {
            throw wrong("The address is too long.");
        }
        for (String part : query.split("&")) {
            if (part.isEmpty()) {
                continue;
            }
            String[] both = part.split("=", 2);
            if (!List.of(names).contains(both[0])) {
                throw wrong(names.length == 0 ? "Nothing can be chosen here."
                        : "Only these can stand in the address: " + String.join(", ", names) + ".");
            }
            if (this.values.put(both[0], decode(both.length > 1 ? both[1] : "")) != null) {
                throw wrong(both[0] + " stands in the address more than once.");
            }
        }
    }

    static @NotNull Refusal wrong(@NotNull String message) {
        return new Refusal(400, message);
    }

    private static @NotNull String decode(@NotNull String text) {
        try {
            return URLDecoder.decode(text, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ex) {
            throw wrong("There is a % in the address that stands for nothing.");
        }
    }

    /** Empty when it is not there. */
    @NotNull String text(@NotNull String name) {
        return this.values.getOrDefault(name, "");
    }

    /** The block that a coordinate is in. */
    int block(@NotNull String name) {
        return block(name, text(name));
    }

    private static int block(@NotNull String name, @NotNull String text) {
        double number = NUMBER.matcher(text).matches() ? Double.parseDouble(text) : Double.NaN;
        // Also when it is no number
        if (!(Math.abs(number) <= FARTHEST)) {
            throw wrong(name + " has to be a number from -" + FARTHEST + " to " + FARTHEST + ".");
        }
        return (int) Math.floor(number);
    }

    /** x and z, as in 120,-40. */
    int @NotNull [] place(@NotNull String name) {
        String[] both = text(name).split(",", -1);
        if (both.length != 2) {
            throw wrong(name + " has to be x and z, such as 120,-40.");
        }
        return new int[] {block(name, both[0]), block(name, both[1])};
    }

    int count(@NotNull String name, int least, int most) {
        String text = text(name);
        int count = COUNT.matcher(text).matches() ? Integer.parseInt(text) : -1;
        if (count < least || count > most) {
            throw wrong(name + " has to be a whole number from " + least + " to " + most + ".");
        }
        return count;
    }
}
