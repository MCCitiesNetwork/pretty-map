package com.minecraftcitiesnetwork.prettymap.shape;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import org.jetbrains.annotations.NotNull;

/**
 * Gets the game's own file from Mojang, for its textures. They belong to Mojang and may not be passed on, so they are
 * not part of this plugin: every server fetches its own copy, once its owner has agreed.
 */
public final class ClientJar {

    private static final URI VERSIONS = URI.create("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json");

    private ClientJar() {
    }

    public static @NotNull Path get(@NotNull Path folder, @NotNull String minecraftVersion) throws IOException {
        Path file = folder.resolve("minecraft-" + minecraftVersion + ".jar");
        if (Files.exists(file)) {
            return file;
        }
        try (HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build()) {
            String details = null;
            for (JsonElement version : json(client, VERSIONS).getAsJsonArray("versions")) {
                if (version.getAsJsonObject().get("id").getAsString().equals(minecraftVersion)) {
                    details = version.getAsJsonObject().get("url").getAsString();
                }
            }
            if (details == null) {
                throw new IOException("Mojang has no Minecraft " + minecraftVersion);
            }
            JsonObject jar = json(client, URI.create(details)).getAsJsonObject("downloads").getAsJsonObject("client");
            byte[] content = send(client, URI.create(jar.get("url").getAsString()),
                    HttpResponse.BodyHandlers.ofByteArray());
            String sum = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(content));
            if (!sum.equals(jar.get("sha1").getAsString())) {
                throw new IOException("The download from Mojang arrived damaged");
            }
            Files.createDirectories(folder);
            Path fresh = folder.resolve(file.getFileName() + ".new");
            Files.write(fresh, content);
            return Files.move(fresh, file);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IOException("Stopped while downloading", ex);
        } catch (NoSuchAlgorithmException ex) {
            throw new IOException(ex);
        }
    }

    private static @NotNull JsonObject json(@NotNull HttpClient client, @NotNull URI from)
            throws IOException, InterruptedException {
        return JsonParser.parseString(send(client, from, HttpResponse.BodyHandlers.ofString())).getAsJsonObject();
    }

    private static <T> @NotNull T send(@NotNull HttpClient client, @NotNull URI from,
                                       @NotNull HttpResponse.BodyHandler<T> as)
            throws IOException, InterruptedException {
        HttpResponse<T> answer = client.send(HttpRequest.newBuilder(from).timeout(Duration.ofMinutes(5)).build(), as);
        if (answer.statusCode() != 200) {
            throw new IOException(from.getHost() + " answered " + answer.statusCode());
        }
        return answer.body();
    }
}
