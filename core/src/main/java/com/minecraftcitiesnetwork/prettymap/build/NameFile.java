package com.minecraftcitiesnetwork.prettymap.build;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;
import org.jetbrains.annotations.NotNull;

/** Files to which names are only ever added, one in each line. Where a name stands is its number for good. */
final class NameFile {

    private NameFile() {
    }

    /**
     * After a kill or a power cut the last name may be there only in part, or as zeros. Its number may be in use, so it stays taken.
     *
     * @param lost gives a name that nobody knows in place of such a one, by its number
     */
    static @NotNull List<String> read(@NotNull Path file, @NotNull IntFunction<String> lost) throws IOException {
        if (Files.notExists(file)) {
            return List.of();
        }
        String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        List<String> names = new ArrayList<>(text.lines().toList());
        for (int i = 0; i < names.size(); i++) {
            boolean isCut = i == names.size() - 1 && !text.endsWith("\n");
            if (isCut || names.get(i).isBlank() || names.get(i).chars().anyMatch(Character::isISOControl)) {
                names.set(i, lost.apply(i));
            }
        }
        return names;
    }
}
