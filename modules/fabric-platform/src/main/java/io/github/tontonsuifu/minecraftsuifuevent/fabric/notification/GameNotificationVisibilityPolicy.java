package io.github.tontonsuifu.minecraftsuifuevent.fabric.notification;

import io.github.tontonsuifu.minecraftsuifuevent.fabric.recovery.RecoveryRuntimeStatus;

import java.util.Objects;

/**
 * GAME-001中に秘匿するバニラ全体通知を判定する。
 *
 * <p>死亡通知と実績達成通知には、プレイヤー名と行動相手が含まれ得る。
 * 共有インベントリ・共有体力から同じグループの参加者を推測できないよう、
 * 試合中だけこれらの通知を全体チャットへ流さない。</p>
 */
public final class GameNotificationVisibilityPolicy {
    private static final String DEATH_TRANSLATION_PREFIX = "death.";
    private static final String ADVANCEMENT_TRANSLATION_PREFIX = "chat.type.advancement.";

    private GameNotificationVisibilityPolicy() {
    }

    /**
     * 指定された翻訳キーの全体通知を抑止するか判定する。
     *
     * @param status 現在のGAME-001実行状態
     * @param translationKey 全体通知の最上位翻訳キー
     * @return 試合中の死亡または実績達成通知なら{@code true}
     */
    public static boolean shouldSuppress(
            RecoveryRuntimeStatus status,
            String translationKey
    ) {
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(translationKey, "translationKey");
        if (status != RecoveryRuntimeStatus.RUNNING) {
            return false;
        }
        return translationKey.startsWith(DEATH_TRANSLATION_PREFIX)
                || translationKey.startsWith(ADVANCEMENT_TRANSLATION_PREFIX);
    }
}
