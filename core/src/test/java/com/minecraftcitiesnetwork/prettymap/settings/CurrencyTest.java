package com.minecraftcitiesnetwork.prettymap.settings;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.BasicConfigurationNode;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;

class CurrencyTest {

    @Test
    void centsShowOnlyWhenThereAreSome() {
        Assertions.assertEquals("$1,250", new Currency("${amount}").of(1250, Locale.ENGLISH));
        Assertions.assertEquals("99.50 €", new Currency("{amount} €").of(99.5, Locale.ENGLISH));
        Assertions.assertEquals("1.250 €", new Currency("{amount} €").of(1250, Locale.GERMAN));
        Assertions.assertEquals("99,50 €", new Currency("{amount} €").of(99.5, Locale.GERMAN));
        Assertions.assertEquals("Infinity", new Currency("{amount}").of(Double.POSITIVE_INFINITY, Locale.ENGLISH));
    }

    @Test
    void aFormWithoutAPlaceForTheNumberIsNotTaken() throws SerializationException {
        List<String> problems = new ArrayList<>();
        ConfigurationNode file = BasicConfigurationNode.root();
        file.node("currency").set("$");
        Assertions.assertEquals("${amount}", Currency.read(file, new SettingReader(problems::add), "${amount}").form());
        Assertions.assertEquals(1, problems.size());
    }
}
