package com.minecraftcitiesnetwork.prettymap.skin;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.jetbrains.annotations.NotNull;

/** Asks websites which skin a player wears, and for the pictures of skins. Its methods wait for the answer, so not on the main thread. */
public final class SkinDownload implements AutoCloseable {

    private static final int LARGEST = 64 * 1024;
    private static final int FOUND = 200;
    private static final Duration PATIENCE = Duration.ofSeconds(20);

    private final LateClient client = new LateClient(HttpClient.newBuilder().connectTimeout(PATIENCE).followRedirects(HttpClient.Redirect.NORMAL));

    /** The file of a skin. @param websites of which one has skins */
    public byte @NotNull [] skin(@NotNull String id, @NotNull SkinWebsites websites) throws IOException, InterruptedException {
        return get(URI.create(websites.skins().replace(SkinWebsites.SKIN, id)));
    }

    /**
     * The id of the skin that a player wears.
     *
     * @param player   their name or id
     * @param websites of which one knows players
     */
    public @NotNull String skinOf(@NotNull String player, @NotNull SkinWebsites websites) throws IOException, InterruptedException {
        URI address = URI.create(websites.players().replace(SkinWebsites.PLAYER, URLEncoder.encode(player, StandardCharsets.UTF_8)));
        String skin = SkinAddress.inAnswer(new String(get(address), StandardCharsets.UTF_8));
        if (skin == null) {
            throw new IOException(address.getHost() + " knows no skin");
        }
        return skin;
    }

    private byte @NotNull [] get(@NotNull URI address) throws IOException, InterruptedException {
        CompletableFuture<HttpResponse<byte[]>> answer = this.client.get().sendAsync(HttpRequest.newBuilder(address).build(),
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
        this.client.close();
    }
}
