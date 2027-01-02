package com.minecraftcitiesnetwork.prettymap.shape;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SwampNoiseTest {

    /** The numbers are what the game's own noise gives. */
    @ParameterizedTest
    @CsvSource({"0, 0, 0", "1.5, 2.25, .61264634", "-7.3, 4.1, .67361945", "100.0225, -50.5, -.14007132",
            "-300.1, -812.9, -.56196094", ".0225, .045, .096459225"})
    void isTheNoiseOfTheGame(double x, double z, float expected) {
        Assertions.assertEquals(expected, new SwampNoise().at(x, z));
    }
}
