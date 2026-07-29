package io.github.tontonsuifu.minecraftsuifuevent.fabric.notification;

import io.github.tontonsuifu.minecraftsuifuevent.fabric.recovery.FabricRecoveryRegistrar;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.recovery.RecoveryRuntimeStatus;
import net.minecraft.server.MinecraftServer;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;

import java.util.Objects;

/**
 * Minecraftの全体通知をGAME-001の秘匿ルールへ接続する窓口。
 */
public final class ServerEventNotificationRuntime {
    private ServerEventNotificationRuntime() {
    }

    /**
     * 全体通知をクライアントへ送る前に呼び、試合中の秘匿対象だけを抑止する。
     *
     * <p>翻訳可能テキスト以外、またはGAME-001の試合外では常に{@code false}を返す。
     * そのため通常チャット、管理メッセージ、試合終了後のバニラ通知は変化しない。</p>
     *
     * @param server 通知を送ろうとするサーバー
     * @param message 送信予定の全体通知
     * @return 通知を抑止する場合は{@code true}
     */
    public static boolean shouldSuppress(MinecraftServer server, Text message) {
        Objects.requireNonNull(server, "server");
        Objects.requireNonNull(message, "message");
        if (!(message.getContent() instanceof TranslatableTextContent content)) {
            return false;
        }
        RecoveryRuntimeStatus status = FabricRecoveryRegistrar.currentStatus(server)
                .orElse(RecoveryRuntimeStatus.EMPTY);
        return GameNotificationVisibilityPolicy.shouldSuppress(status, content.getKey());
    }
}
