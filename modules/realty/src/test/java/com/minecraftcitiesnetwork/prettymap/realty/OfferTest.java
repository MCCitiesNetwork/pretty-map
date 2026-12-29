package com.minecraftcitiesnetwork.prettymap.realty;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.Shape;
import com.minecraftcitiesnetwork.prettymap.settings.Messages;
import java.io.BufferedReader;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class OfferTest {

    private static final Offer SALE = Objects.requireNonNull(Offer.sale(12_000.0, false));

    /** @param lines what stands in the file of the module */
    private static RealtySettings settings(String... lines) throws ConfigurateException {
        ConfigurationNode file = YamlConfigurationLoader.builder().source(() -> new BufferedReader(new StringReader(
                String.join("\n", lines)))).build().load();
        return RealtySettings.read(file, problem -> Assertions.fail(problem));
    }

    private static RealtySettings file(String name) throws ConfigurateException {
        return RealtySettings.read(YamlConfigurationLoader.builder().url(OfferTest.class.getResource(name)).build().load(),
                problem -> Assertions.fail(problem));
    }

    private static Marker show(RealtySettings settings, Offer offer) {
        return new PlotMarkers(settings, Messages.english()).of(Marker.ground(List.of(new Shape.Corner(0, 0), new Shape.Corner(9, 0),
                new Shape.Corner(9, 9))), "world", "c-104", offer);
    }

    private static String text(Offer offer) throws ConfigurateException {
        return show(settings("other-plots: true"), offer).detail();
    }

    @Test
    void aPlotWithAPriceIsForSale() throws ConfigurateException {
        Assertions.assertEquals("**For sale:** $12,000", text(SALE));
        Assertions.assertEquals("**For sale:** $99.50", text(Offer.sale(99.5, false)));
    }

    @Test
    void anAuctionNeedsNoPrice() throws ConfigurateException {
        Assertions.assertEquals("**Up for auction**", text(Offer.sale(null, true)));
    }

    @Test
    void aPlotWithoutAPriceIsNotForSale() throws ConfigurateException {
        Assertions.assertNull(Offer.sale(null, false));
        Assertions.assertEquals("Not on offer", text(Offer.NONE));
    }

    @Test
    void rentSaysForHowLong() throws ConfigurateException {
        Assertions.assertEquals("**For rent:** $1,450 for 14 days", text(Offer.rent(1450, 14 * 86_400)));
        Assertions.assertEquals("**For rent:** $5.25 for 1 day", text(Offer.rent(5.25, 86_400)));
        Assertions.assertEquals("**For rent:** $5 for 36 hours", text(Offer.rent(5, 36 * 3_600)));
        Assertions.assertEquals("**For rent:** $5 for 1 minute", text(Offer.rent(5, 10)));
    }

    @Test
    void anOldFileMeansTheSameAsTheOneOfThisVersion() throws ConfigurateException {
        RealtySettings now = file("/config.yml");
        Assertions.assertEquals(now, file("/config-0.1.4.yml"));
        Assertions.assertEquals(now, settings());
        Assertions.assertEquals(Set.of(Offer.Kind.SALE, Offer.Kind.RENT), now.colours().keySet());
        Marker plot = show(now, SALE);
        Assertions.assertEquals(plot.toBuilder().label("c-104").colour(0x2B8A3E).fill(0x2B8A3E, .25).width(2).distance(0, 600).build(), plot);
        Assertions.assertEquals(100, now.walls());
        Assertions.assertEquals("**For sale:** $12,000\n[See the listing](https://a.example/world/c-104)",
                show(settings("listing: 'https://a.example/{world}/{plot}'", "other-plots: true"), SALE).detail());
    }

    @Test
    void looksAndWordsCanBeOthers() throws ConfigurateException {
        RealtySettings own = settings("for-rent: false", "colours: {for-sale: '#010203'}", "opacity: 0.5", "width: 5",
                "farthest: 90", "currency: '{amount} coins'", "walls: false", "read-again-after: 1",
                "texts: {title: 'Plot {plot}', for-sale: 'Zu verkaufen: {price}', details: ['in {world}']}");
        Marker plot = show(own, SALE);
        Assertions.assertEquals("Plot c-104", plot.label());
        Assertions.assertEquals("Zu verkaufen: 12,000 coins\nin world", plot.detail());
        Assertions.assertEquals(List.of(0x010203, .5, 5.0, 90.0), List.of(plot.fill(), plot.fillOpacity(), plot.width(), plot.farthest()));
        Assertions.assertEquals(Set.of(Offer.Kind.SALE), own.colours().keySet());
        Assertions.assertTrue(own.walls() < 0);
        Assertions.assertEquals(60, own.secondsBetweenAll());
        Assertions.assertEquals(100, settings("walls: true").walls());
    }

    @Test
    void plotsCanBeLeftOutBeforeAnybodyAsksTheDatabase() throws ConfigurateException {
        PlotMarkers markers = new PlotMarkers(settings("hide: ['plot:C-104', 'world:world_nether']"), Messages.english());
        Assertions.assertFalse(markers.mayShow(List.of("world"), "c-104"));
        Assertions.assertTrue(markers.mayShow(List.of("world"), "c-105"));
        Assertions.assertFalse(markers.mayShow(List.of("world_nether"), "c-105"));
    }

    @Test
    void whatMakesNoSenseIsTold() throws ConfigurateException {
        List<String> problems = new ArrayList<>();
        ConfigurationNode file = YamlConfigurationLoader.builder().buildAndLoadString("colours: {for-sale: green}\ncurrency: dollars");
        Assertions.assertEquals(settings(), RealtySettings.read(file, problems::add));
        Assertions.assertEquals(2, problems.size());
    }
}
