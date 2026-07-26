package io.github.tontonsuifu.minecraftsuifuevent.fabric.spawn;

import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RandomSafeSpawnLocatorTest {

    @Test
    void injectedRandomGeneratorProducesDeterministicBoundedCoordinates() {
        RandomSafeSpawnLocator first = locatorWithSeed(42);
        RandomSafeSpawnLocator second = locatorWithSeed(42);

        for (int index = 0; index < 32; index++) {
            int firstValue = first.randomCoordinate(-500, 1_000);
            int secondValue = second.randomCoordinate(-500, 1_000);
            assertEquals(firstValue, secondValue);
            assertTrue(firstValue >= -500 && firstValue <= 499);
        }
    }

    private static RandomSafeSpawnLocator locatorWithSeed(long seed) {
        return new RandomSafeSpawnLocator(
                (player, groupId, transactionId) -> Optional.empty(),
                SpawnSearchConfig.defaults(),
                new Random(seed)
        );
    }
}
