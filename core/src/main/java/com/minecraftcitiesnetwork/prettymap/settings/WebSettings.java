package com.minecraftcitiesnetwork.prettymap.settings;

import com.minecraftcitiesnetwork.prettymap.web.Proxies;
import com.minecraftcitiesnetwork.prettymap.web.WebAddress;
import com.minecraftcitiesnetwork.prettymap.web.WebRules;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Required;
import org.spongepowered.configurate.objectmapping.meta.Setting;

/**
 * What stands in web.yml: where the map can be opened, and who may ask for what.
 *
 * @param embedOn      websites that may show the map in their pages, or none for all
 * @param apiQuestions so often one visitor may ask the web API in ten seconds
 * @param apiHide      what the web API does not tell
 */
@ConfigSerializable
public record WebSettings(
        @Setting("address") @Required @NotNull String address,
        @Setting("port") int port,
        @Setting("link") @Nullable String link,
        @Setting("link-previews") @Nullable Boolean linkPreviews,
        @Setting("certificate") @Nullable String certificate,
        @Setting("certificate-key") @Nullable String certificateKey,
        @Setting("web-api") boolean webApi,
        @Setting("api-questions") int apiQuestions,
        @Setting("api-hide") @Nullable List<String> apiHide,
        @Setting("search-engines") @Nullable Boolean searchEngines,
        @Setting("embed-on") @Nullable List<String> embedOn,
        @Setting("live-pages-per-world") int livePagesPerWorld,
        @Setting("trusted-proxies") @Nullable List<String> trustedProxies
) {

    private static final int DEFAULT_PORT = 8110;
    private static final int LEAST_QUESTIONS = 10;
    private static final int MOST_QUESTIONS = 10_000;
    /** Each of them takes a line and some memory for as long as it is open. */
    private static final int MOST_LIVE_PAGES = 100_000;

    public WebSettings {
        // A number that is missing arrives as 0
        port = port <= 0 ? DEFAULT_PORT : port;
        // Files that are not named arrive as null
        certificate = certificate == null ? "" : certificate.strip();
        certificateKey = certificateKey == null ? "" : certificateKey.strip();
        link = fullAddress(link == null ? "" : link, port, certificate.isEmpty());
        linkPreviews = linkPreviews == null || linkPreviews;
        apiQuestions = apiQuestions <= 0 ? WebRules.USUAL.questions() : Math.clamp(apiQuestions, LEAST_QUESTIONS, MOST_QUESTIONS);
        apiHide = words(apiHide).stream().map(word -> word.toLowerCase(Locale.ROOT)).toList();
        searchEngines = searchEngines == null || searchEngines;
        embedOn = words(embedOn);
        livePagesPerWorld = livePagesPerWorld <= 0 ? WebRules.USUAL.livePages() : Math.min(MOST_LIVE_PAGES, livePagesPerWorld);
        trustedProxies = words(trustedProxies);
    }

    private static @NotNull List<String> words(@Nullable List<String> written) {
        return written == null ? List.of() : written.stream().map(String::strip).filter(word -> !word.isEmpty()).toList();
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
        return new WebSettings(this.address, this.port, other, this.linkPreviews, this.certificate, this.certificateKey, this.webApi,
                this.apiQuestions, this.apiHide, this.searchEngines, this.embedOn, this.livePagesPerWorld, this.trustedProxies);
    }

    /** For the web server. Reads all addresses, so keep it. */
    public @NotNull WebRules rules() {
        return new WebRules(this.searchEngines, WebRules.framing(this.embedOn), this.livePagesPerWorld, this.apiQuestions,
                Set.copyOf(this.apiHide), new Proxies(this.trustedProxies));
    }

    /** Where the map can be opened. Without a certificate that is plain http. */
    public @NotNull WebAddress webAddress() {
        // With only one of them https fails with a message, rather than being plain http without a word
        return new WebAddress(this.address, this.port, this.certificate.isEmpty() && this.certificateKey.isEmpty() ? null
                : new WebAddress.Certificate(Path.of(this.certificate), Path.of(this.certificateKey)));
    }
}
