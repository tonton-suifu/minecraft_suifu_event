package io.github.tontonsuifu.minecraftsuifuevent.fabric.mixin;

import io.github.tontonsuifu.minecraftsuifuevent.fabric.notification.ServerEventNotificationRuntime;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.PlayerManager;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * GAME-001中に仲間を推測できるバニラ全体通知だけを抑止する。
 */
@Mixin(PlayerManager.class)
public abstract class PlayerManagerNotificationMixin {
    @Shadow @Final private MinecraftServer server;

    @Inject(
            method = "broadcast(Lnet/minecraft/text/Text;Z)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void minecraftSuifuEvent$hideGroupRevealingNotifications(
            Text message,
            boolean overlay,
            CallbackInfo callbackInfo
    ) {
        if (ServerEventNotificationRuntime.shouldSuppress(server, message)) {
            callbackInfo.cancel();
        }
    }
}
