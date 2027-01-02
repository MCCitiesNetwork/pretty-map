package com.minecraftcitiesnetwork.prettymap.marker;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** The pictures of points: those in the owner's folder, and those that plugins bring. Also that of the app. PNG files only. */
public final class Icons {

    private static final Pattern NAME = Pattern.compile("[a-z0-9_-]{1,64}");
    private static final String ENDING = ".png";
    private static final long PNG = 0x89504E470D0A1A0AL;
    private static final int LARGEST_FILE = 256 * 1024;
    private static final int LARGEST_SIDE = 256;
    private static final String APP = "app-icon.png";
    private static final int LARGEST_APP_FILE = 1024 * 1024;
    /** Browsers do not install an app with a smaller icon, or blur it. */
    private static final int SMALLEST_APP_SIDE = 192;
    private static final int LARGEST_APP_SIDE = 1024;
    /** A file has its size after its mark and the head of its first part. */
    private static final int SIZE_AT = 16;
    private static final int HEAD = 24;

    private final Path folder;
    private final Path appFile;
    private volatile Map<String, byte[]> own = Map.of();
    private volatile byte @Nullable [] app;
    private final Map<String, byte[]> added = new ConcurrentHashMap<>();

    /** @param folder that of the owner's settings, with the icons in a folder in there */
    public Icons(@NotNull Path folder) {
        this.folder = folder.resolve("icons");
        this.appFile = folder.resolve(APP);
    }

    /** Reads the owner's files again. */
    public @NotNull Reading read() throws IOException {
        Files.createDirectories(this.folder);
        Map<String, byte[]> found = new HashMap<>();
        List<String> problems = new ArrayList<>();
        try (Stream<Path> files = Files.list(this.folder)) {
            for (Path file : files.filter(path -> !path.getFileName().toString().startsWith(".")).toList()) {
                String name = file.getFileName().toString();
                try {
                    if (!name.endsWith(ENDING)) {
                        throw new IllegalArgumentException("Icons must be PNG files");
                    }
                    String icon = name.substring(0, name.length() - ENDING.length());
                    found.put(checkName(icon), checkPicture(Files.size(file) > LARGEST_FILE ? new byte[0]
                            : Files.readAllBytes(file)));
                } catch (IllegalArgumentException ex) {
                    problems.add("icons/" + name + ": " + ex.getMessage());
                }
            }
        }
        byte[] foundApp = readApp(problems);
        return new Reading(problems, () -> {
            this.own = Map.copyOf(found);
            this.app = foundApp;
        });
    }

    private byte @Nullable [] readApp(@NotNull List<String> problems) throws IOException {
        if (!Files.exists(this.appFile)) {
            return null;
        }
        byte[] png = Files.size(this.appFile) > LARGEST_APP_FILE ? new byte[0] : Files.readAllBytes(this.appFile);
        if (isPng(png)) {
            ByteBuffer file = ByteBuffer.wrap(png);
            int side = file.getInt(SIZE_AT);
            if (side == file.getInt(SIZE_AT + 4) && side >= SMALLEST_APP_SIDE && side <= LARGEST_APP_SIDE) {
                return png;
            }
        }
        problems.add(APP + ": it must be a square PNG of up to " + LARGEST_APP_FILE / 1024 + " KB, "
                + SMALLEST_APP_SIDE + " to " + LARGEST_APP_SIDE + " pixels wide");
        return null;
    }

    private static boolean isPng(byte @NotNull [] file) {
        return file.length >= HEAD && ByteBuffer.wrap(file).getLong(0) == PNG;
    }

    /** Takes a picture from a plugin. Returns the name that markers use. */
    public @NotNull String add(@NotNull String owner, @NotNull String name, byte @NotNull [] png) {
        String full = owner + "." + checkName(name);
        this.added.put(full, checkPicture(png.clone()));
        return full;
    }

    public void removeAllOf(@NotNull String owner) {
        this.added.keySet().removeIf(name -> name.lastIndexOf('.') == owner.length() && name.startsWith(owner));
    }

    public byte @Nullable [] get(@NotNull String name) {
        byte[] icon = this.own.get(name);
        return icon == null ? this.added.get(name) : icon;
    }

    /** The owner's own icon for the map as an app, or null. */
    public byte @Nullable [] app() {
        return this.app;
    }

    private static @NotNull String checkName(@NotNull String name) {
        if (!NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("The name of an icon can only have lowercase letters, digits, dashes"
                    + " and underscores: " + name);
        }
        return name;
    }

    private static byte @NotNull [] checkPicture(byte @NotNull [] png) {
        ByteBuffer file = ByteBuffer.wrap(png);
        if (!isPng(png) || png.length > LARGEST_FILE
                || !isSide(file.getInt(SIZE_AT)) || !isSide(file.getInt(SIZE_AT + 4))) {
            throw new IllegalArgumentException("An icon must be a PNG of up to " + LARGEST_FILE / 1024 + " KB and "
                    + LARGEST_SIDE + " x " + LARGEST_SIDE + " pixels");
        }
        return png;
    }

    private static boolean isSide(int pixels) {
        return pixels > 0 && pixels <= LARGEST_SIDE;
    }
}
