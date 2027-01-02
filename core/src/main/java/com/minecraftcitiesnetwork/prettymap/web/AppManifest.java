package com.minecraftcitiesnetwork.prettymap.web;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.nio.ByteBuffer;
import java.util.Arrays;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Tells browsers how to install the map as an app. */
final class AppManifest {

    /** The sky behind the map, as in map.css. */
    private static final String SKY = "#a9cdea";
    /** Where a PNG file has its width. The height follows. */
    private static final int WIDTH_AT = 16;

    private AppManifest() {
    }

    /**
     * All addresses go from where this is, as a web server in front may have the map in a folder.
     *
     * @param icon  a PNG file
     * @param isOwn whether the icon is the owner's. Ours may be cut to any form
     * @param sky   the owner's colour for the sky, or null
     */
    static @NotNull String of(@NotNull String title, byte @NotNull [] icon, boolean isOwn, @Nullable String sky) {
        ByteBuffer file = ByteBuffer.wrap(icon);
        JsonObject picture = new JsonObject();
        // Installed apps look for a new icon only when it has another address
        picture.addProperty("src", "app.png?v=" + Integer.toHexString(Arrays.hashCode(icon)));
        picture.addProperty("sizes", file.getInt(WIDTH_AT) + "x" + file.getInt(WIDTH_AT + Integer.BYTES));
        picture.addProperty("type", "image/png");
        picture.addProperty("purpose", isOwn ? "any" : "any maskable");
        JsonArray icons = new JsonArray();
        icons.add(picture);
        JsonObject app = new JsonObject();
        app.addProperty("name", title);
        app.addProperty("start_url", "./");
        app.addProperty("scope", "./");
        app.addProperty("display", "standalone");
        app.addProperty("background_color", sky == null ? SKY : sky);
        app.addProperty("theme_color", sky == null ? SKY : sky);
        app.add("icons", icons);
        return app.toString();
    }
}
