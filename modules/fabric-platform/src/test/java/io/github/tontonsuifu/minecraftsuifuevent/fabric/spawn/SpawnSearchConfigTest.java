package io.github.tontonsuifu.minecraftsuifuevent.fabric.spawn;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SpawnSearchConfigTest {

    @Test
    void defaultsAreOneThousandByOneThousandAroundOrigin() {
        SpawnSearchConfig config = SpawnSearchConfig.defaults();

        assertEquals(-500, config.minimumX());
        assertEquals(499, config.maximumX());
        assertEquals(-500, config.minimumZ());
        assertEquals(499, config.maximumZ());
        assertEquals(1_000, config.widthX());
        assertEquals(1_000, config.widthZ());
    }

    @Test
    void supportsConfigurableCenterAndOddWidth() {
        SpawnSearchConfig config = new SpawnSearchConfig(100, -200, 5, 3, 1, 0, 0);

        assertEquals(98, config.minimumX());
        assertEquals(102, config.maximumX());
        assertEquals(-201, config.minimumZ());
        assertEquals(-199, config.maximumZ());
    }

    @Test
    void rejectsUnboundedOrInvalidSearchSettings() {
        assertThrows(IllegalArgumentException.class,
                () -> new SpawnSearchConfig(0, 0, 0, 1, 1, 0, 0));
        assertThrows(IllegalArgumentException.class,
                () -> new SpawnSearchConfig(0, 0, 1, 1, 0, 0, 0));
        assertThrows(IllegalArgumentException.class,
                () -> new SpawnSearchConfig(0, 0, 1, 1, 1, -1, 0));
        assertThrows(IllegalArgumentException.class,
                () -> new SpawnSearchConfig(0, 0, 1, 1, 1, 0, Double.NaN));
        assertThrows(ArithmeticException.class,
                () -> new SpawnSearchConfig(Integer.MAX_VALUE, 0, 3, 1, 1, 0, 0));
    }
}
