package com.minecraftcitiesnetwork.prettymap.skin;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;

/** Gets skins from Mojang, and asks a website which one a player wears. Its methods wait for the answer, so not on the main thread. */
public final class SkinDownload implements AutoCloseable {

    public static final URI MOJANG = URI.create("https://textures.minecraft.net/texture/");
    /** Where the player belongs in the address of the website. */
    public static final String PLAYER = "{player}";
    public static final String PLAYER_DB = "https://playerdb.co/api/player/minecraft/" + PLAYER;

    private static final int LARGEST = 64 * 1024;
    private static final int FOUND = 200;
    private static final Duration PATIENCE = Duration.ofSeconds(20);

    private final URI skins;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(PATIENCE).followRedirects(HttpClient.Redirect.NORMAL).build();

    /** @param skins where skins come from; the id of one is added */
    public SkinDownload(@NotNull URI skins) {
        this.skins = skins;
    }

    /**
     * What an owner wrote as the website that knows players: an address, or an empty text for none.
     *
     * @param problems hears when it makes no sense. The usual one then takes its place
     */
    public static @NotNull String website(@NotNull String written, @NotNull Consumer<String> problems) {
        String address = written.strip();
        if (address.equals("none")) {
            return "";
        }
        try {
            URI example = URI.create(address.replace(PLAYER, "Steve"));
            if (address.contains(PLAYER) && example.getHost() != null && example.getScheme() != null
                    && List.of("https", "http").contains(example.getScheme())) {
                return address;
            }
        } catch (IllegalArgumentException ex) {
            // Told below
        }
        problems.accept("heads-from has to be an address with " + PLAYER + " in it, or none");
        return PLAYER_DB;
    }

    /** The file of a skin. */
    public byte @NotNull [] skin(@NotNull String id) throws IOException, InterruptedException {
        return get(this.skins.resolve(id));
    }

    /**
     * The id of the skin that a player wears.
     *
     * @param player  their name or id
     * @param website as {@link #website} gives it, and not empty
     */
    public @NotNull String skinOf(@NotNull String player, @NotNull String website) throws IOException, InterruptedException {
        URI address = URI.create(website.replace(PLAYER, URLEncoder.encode(player, StandardCharsets.UTF_8)));
        String skin = SkinAddress.inAnswer(new String(get(address), StandardCharsets.UTF_8));
        if (skin == null) {
            throw new IOException(address.getHost() + " knows no skin");
        }
        return skin;
    }

    private byte @NotNull [] get(@NotNull URI address) throws IOException, InterruptedException {
        CompletableFuture<HttpResponse<byte[]>> answer = this.client.sendAsync(HttpRequest.newBuilder(address).build(),
                HttpResponse.BodyHandlers.limiting(HttpResponse.BodyHandlers.ofByteArray(), LARGEST));
        try {
            // The client's own time limit ends when the first bytes arrive; this one covers all of them
            HttpResponse<byte[]> whole = answer.get(PATIENCE.toMillis(), TimeUnit.MILLISECONDS);
            if (whole.statusCode() != FOUND) {
                throw new IOException(address.getHost() + " answered " + whole.statusCode());
            }
            return whole.body();
        } catch (ExecutionException ex) {
            throw new IOException(ex.getCause());
        } catch (TimeoutException ex) {
            throw new IOException(address.getHost() + " took too long", ex);
        } finally {
            answer.cancel(true);
        }
    }

    @Override
    public void close() {
        this.client.shutdownNow();
    }
}
