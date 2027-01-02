package com.minecraftcitiesnetwork.prettymap.command;

import com.minecraftcitiesnetwork.prettymap.PrettyMap;
import com.minecraftcitiesnetwork.prettymap.settings.PrettyMapSettings;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** What the command asks of the plugin. Main thread only, and so are all answers. */
public interface MapOwner {

    /** How far the map is. */
    enum State { NOT_ACCEPTED, STARTING, FAILED, RUNNING }

    @NotNull State state();

    /** Null unless it is running. */
    @Nullable PrettyMap map();

    @NotNull PrettyMapSettings settings();

    /**
     * Agrees to the download and starts the map, or tries again after that went wrong.
     *
     * @param done hears whether the map runs now
     */
    void accept(@NotNull Consumer<Boolean> done);

    /** Players get this address from now on. The answer says how that went. */
    void chooseLink(@NotNull String link, @NotNull Consumer<String> answer);

    /** Stops drawing, also over a restart, or goes on with it. The answer says how that went. */
    void pause(boolean isPaused, @NotNull Consumer<String> answer);

    /** Puts a copy of a file of the page into the owner's folder, unless there is one. The answer says how that went. */
    void copyPageFile(@NotNull String name, @NotNull Consumer<String> answer);

    /** The names of all layers that the map has now, by their ids. */
    @NotNull Map<String, String> layers();

    /** The version of the plugin. */
    @NotNull String version();

    /** Whether each module runs, by their names. */
    @NotNull Map<String, Boolean> modules();

    /**
     * Finds out how much room the map takes on the disk, which may take some seconds.
     *
     * @param answer hears it in bytes, and nothing when it cannot be found out
     */
    void measure(@NotNull Consumer<Long> answer);

    /**
     * Looks which files with settings are no longer as they were at the last start or reload, as nothing follows them until the next one.
     *
     * @param answer hears their names
     */
    void findChangedFiles(@NotNull Consumer<List<String>> answer);

    /** Reads the settings and markers again, and says how that went, maybe in several messages. */
    void reload(@NotNull Consumer<String> answer);
}
