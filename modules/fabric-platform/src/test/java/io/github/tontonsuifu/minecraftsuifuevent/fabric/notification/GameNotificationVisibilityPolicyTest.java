package io.github.tontonsuifu.minecraftsuifuevent.fabric.notification;

import io.github.tontonsuifu.minecraftsuifuevent.fabric.recovery.RecoveryRuntimeStatus;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameNotificationVisibilityPolicyTest {

    @Test
    void 実行中は死亡通知を抑止する() {
        assertTrue(GameNotificationVisibilityPolicy.shouldSuppress(
                RecoveryRuntimeStatus.RUNNING,
                "death.attack.player"
        ));
    }

    @Test
    void 実行中は実績達成通知を抑止する() {
        assertTrue(GameNotificationVisibilityPolicy.shouldSuppress(
                RecoveryRuntimeStatus.RUNNING,
                "chat.type.advancement.challenge"
        ));
    }

    @Test
    void 試合外と通常チャットは抑止しない() {
        assertFalse(GameNotificationVisibilityPolicy.shouldSuppress(
                RecoveryRuntimeStatus.EMPTY,
                "death.attack.player"
        ));
        assertFalse(GameNotificationVisibilityPolicy.shouldSuppress(
                RecoveryRuntimeStatus.RUNNING,
                "chat.type.text"
        ));
    }
}
