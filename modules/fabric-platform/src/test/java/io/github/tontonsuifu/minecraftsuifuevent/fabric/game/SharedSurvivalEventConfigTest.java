package io.github.tontonsuifu.minecraftsuifuevent.fabric.game;

import io.github.tontonsuifu.minecraftsuifuevent.fabric.spawn.SpawnSearchConfig;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SharedSurvivalEventConfigTest {

    @Test
    void borderAndSpawnSearchUseSameCenterAndThousandBlockRange() {
        SharedSurvivalEventConfig config =
                SharedSurvivalEventConfig.defaults();
        SpawnSearchConfig search = config.spawnSearchConfig();

        assertEquals(0, config.centerX());
        assertEquals(0, config.centerZ());
        assertEquals(1_000.0D, config.borderSize());
        assertEquals(config.centerX(), search.centerX());
        assertEquals(config.centerZ(), search.centerZ());
        assertEquals(config.widthX(), search.widthX());
        assertEquals(config.widthZ(), search.widthZ());
    }
}
