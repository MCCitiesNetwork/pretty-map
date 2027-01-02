package com.minecraftcitiesnetwork.prettymap.build;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** What a map draws next. On a busy computer it may have to be asked several times, as it passes empty patches only for some milliseconds at once. */
final class NextTask {

    private NextTask() {
    }

    static @Nullable WorldDrawing.Task of(@NotNull WorldDrawing map, long now) {
        WorldDrawing.Task task = map.next(now);
        while (task == null && map.isPassing()) {
            task = map.next(now);
        }
        return task;
    }
}
