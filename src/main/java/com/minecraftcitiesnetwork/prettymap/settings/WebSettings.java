package com.minecraftcitiesnetwork.prettymap.settings;

import com.minecraftcitiesnetwork.prettymap.web.WebAddress;
import java.nio.file.Path;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Required;
import org.spongepowered.configurate.objectmapping.meta.Setting;

/** What stands in web.yml: where the map can be opened, and who may ask for what. */
@ConfigSerializable
public record WebSettings(
        @Setting("address") @Required @NotNull String address,
        @Setting("port") int port,
        @Setting("link") @Nullable String link,
        @Setting("link-previews") @Nullable Boolean linkPreviews,
        @Setting("certificate") @Nullable String certificate,
        @Setting("certificate-key") @Nullable String certificateKey,
        @Setting("web-api") boolean webApi
) {

    private static final int DEFAULT_PORT = 8110;

    public WebSettings {
        // A number that is missing arrives as 0
        port = port <= 0 ? DEFAULT_PORT : port;
        // Files that are not named arrive as null
        certificate = certificate == null ? "" : certificate.strip();
        certificateKey = certificateKey == null ? "" : certificateKey.strip();
        link = fullAddress(link == null ? "" : link, port, certificate.isEmpty());
        linkPreviews = linkPreviews == null || linkPreviews;
    }

    /**
     * People write map.example.com, but a link needs to say how to get there. The map's own port knows no https without a
     * certificate; everything else has a web server in front.
     */
    private static @NotNull String fullAddress(@NotNull String written, int port, boolean isPlain) {
        String address = written.replaceAll("\\s", "");
        if (address.isEmpty() || address.matches("(?i)https?://.*")) {
            return address;
        }
        return (isPlain && address.matches("[^/]*:" + port + "(/.*)?") ? "http://" : "https://") + address;
    }

    /** The same with this link. */
    @NotNull WebSettings withLink(@NotNull String other) {
        return new WebSettings(this.address, this.port, other, this.linkPreviews, this.certificate, this.certificateKey, this.webApi);
    }

    /** Where the map can be opened. Without a certificate that is plain http. */
    public @NotNull WebAddress webAddress() {
        // With only one of them https fails with a message, rather than being plain http without a word
        return new WebAddress(this.address, this.port, this.certificate.isEmpty() && this.certificateKey.isEmpty() ? null
                : new WebAddress.Certificate(Path.of(this.certificate), Path.of(this.certificateKey)));
    }
}
