package io.github.tontonsuifu.minecraftsuifuevent.fabric.mixin;

import io.github.tontonsuifu.minecraftsuifuevent.fabric.inventory.SharedInventoryRuntime;
import net.minecraft.network.packet.c2s.play.ClickSlotC2SPacket;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * バニラがスロット操作を検証・適用した直後に、通常在庫36枠を共有正本へ確定します。
 */
@Mixin(ServerPlayNetworkHandler.class)
public abstract class ServerPlayNetworkHandlerMixin {
    @Shadow
    public ServerPlayerEntity player;

    @Inject(method = "onClickSlot", at = @At("RETURN"))
    private void minecraftSuifuEvent$commitSharedInventory(
            ClickSlotC2SPacket packet,
            CallbackInfo callbackInfo
    ) {
        SharedInventoryRuntime.commitFromPlayer(player);
    }
}
