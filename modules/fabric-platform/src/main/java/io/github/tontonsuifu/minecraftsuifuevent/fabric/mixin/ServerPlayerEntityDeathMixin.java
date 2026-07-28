package io.github.tontonsuifu.minecraftsuifuevent.fabric.mixin;

import io.github.tontonsuifu.minecraftsuifuevent.fabric.health.SharedHealthRuntime;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * トーテム等で回避されず、バニラの死亡処理へ到達したプレイヤーだけを通知します。
 */
@Mixin(ServerPlayerEntity.class)
public abstract class ServerPlayerEntityDeathMixin {

    @Inject(method = "onDeath", at = @At("HEAD"))
    private void minecraftSuifuEvent$confirmGroupDeath(
            DamageSource damageSource,
            CallbackInfo callbackInfo
    ) {
        SharedHealthRuntime.afterDeathConfirmed((ServerPlayerEntity) (Object) this);
    }
}
