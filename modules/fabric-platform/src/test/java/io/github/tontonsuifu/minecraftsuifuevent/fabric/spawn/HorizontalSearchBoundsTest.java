package io.github.tontonsuifu.minecraftsuifuevent.fabric.spawn;

import net.minecraft.world.border.WorldBorder;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HorizontalSearchBoundsTest {

    @Test
    void intersectsConfiguredAreaWithWorldBorderUsingBlockCenters() {
        SpawnSearchConfig config = new SpawnSearchConfig(0, 0, 1_000, 1_000, 1, 0, 0);
        WorldBorder border = new WorldBorder();
        border.setCenter(100, -100);
        border.setSize(200);

        HorizontalSearchBounds bounds =
                HorizontalSearchBounds.intersect(config, border).orElseThrow();

        assertEquals(0, bounds.minimumX());
        assertEquals(199, bounds.maximumX());
        assertEquals(-200, bounds.minimumZ());
        assertEquals(-1, bounds.maximumZ());
    }

    @Test
    void returnsEmptyWhenConfiguredAreaAndBorderDoNotOverlap() {
        SpawnSearchConfig config = new SpawnSearchConfig(0, 0, 10, 10, 1, 0, 0);
        WorldBorder border = new WorldBorder();
        border.setCenter(1_000, 1_000);
        border.setSize(10);

        Optional<HorizontalSearchBounds> result =
                HorizontalSearchBounds.intersect(config, border);

        assertTrue(result.isEmpty());
    }
}
