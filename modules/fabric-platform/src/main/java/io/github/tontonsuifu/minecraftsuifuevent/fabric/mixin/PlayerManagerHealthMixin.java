package io.github.tontonsuifu.minecraftsuifuevent.fabric.mixin;

import io.github.tontonsuifu.minecraftsuifuevent.fabric.health.SharedHealthRuntime;
import net.minecraft.network.ClientConnection;
import net.minecraft.server.PlayerManager;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * プレイヤー接続完了後に、未接続中も保持された共有体力状態を復元します。
 */
@Mixin(PlayerManager.class)
public abstract class PlayerManagerHealthMixin {

    @Inject(method = "onPlayerConnect", at = @At("RETURN"))
    private void minecraftSuifuEvent$restoreSharedHealth(
            ClientConnection connection,
            ServerPlayerEntity player,
            ConnectedClientData clientData,
            CallbackInfo callbackInfo
    ) {
        SharedHealthRuntime.restoreOnJoin(player);
    }
}
