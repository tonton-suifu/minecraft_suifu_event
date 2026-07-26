package io.github.tontonsuifu.minecraftsuifuevent.fabric.persistence;

import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory.GroupInventoryRegistry;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.DynamicRegistryManager;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertThrows;

class GroupInventoryNbtCodecTest {
    /*
     * Loom 1.9の通常JUnitではMinecraft Bootstrapのmapped runtimeアクセスが成立しないため、
     * 実ItemStackのData Components往復はrunServer統合テストで確認する。
     * ここではBootstrap不要のpayload境界・破損判定だけを自動検証する。
     */
    private static final GroupInventoryNbtCodec CODEC =
            new GroupInventoryNbtCodec(DynamicRegistryManager.EMPTY);

    @Test
    void payloadの途中切れを破損として拒否する() {
        GroupInventoryRegistry<ItemStack> registry =
                new GroupInventoryRegistry<>(ItemStack::copy);
        byte[] complete = CODEC.encode(registry);
        byte[] truncated = Arrays.copyOf(complete, complete.length - 1);

        assertThrows(CheckpointFormatException.class, () -> CODEC.decode(truncated));
    }

    @Test
    void payload末尾の余分なデータを拒否する() {
        GroupInventoryRegistry<ItemStack> registry =
                new GroupInventoryRegistry<>(ItemStack::copy);
        byte[] complete = CODEC.encode(registry);
        byte[] appended = Arrays.copyOf(complete, complete.length + 1);

        assertThrows(CheckpointFormatException.class, () -> CODEC.decode(appended));
    }

    @Test
    void 空payloadと上限超過payloadを拒否する() {
        assertThrows(CheckpointFormatException.class, () -> CODEC.decode(new byte[0]));
        assertThrows(
                CheckpointFormatException.class,
                () -> CODEC.decode(new byte[GroupInventoryNbtCodec.MAX_PAYLOAD_BYTES + 1])
        );
    }
}
