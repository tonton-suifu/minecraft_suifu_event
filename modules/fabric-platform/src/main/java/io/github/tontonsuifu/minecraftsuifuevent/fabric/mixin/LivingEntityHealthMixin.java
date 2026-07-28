package io.github.tontonsuifu.minecraftsuifuevent.fabric.mixin;

import io.github.tontonsuifu.minecraftsuifuevent.fabric.health.SharedHealthRuntime;
import net.minecraft.entity.LivingEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * バニラが通常体力を確定した直後に、サーバープレイヤーの値だけを共有正本へ通知します。
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityHealthMixin {

    @Inject(method = "setHealth", at = @At("RETURN"))
    private void minecraftSuifuEvent$afterHealthChanged(
            float health,
            CallbackInfo callbackInfo
    ) {
        Object self = this;
        if (self instanceof ServerPlayerEntity player) {
            SharedHealthRuntime.afterVanillaHealthChanged(player);
        }
    }
}
