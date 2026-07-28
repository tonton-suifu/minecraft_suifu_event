package io.github.tontonsuifu.minecraftsuifuevent.fabric.game;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.border.WorldBorder;

import java.util.Objects;

/**
 * 次のGAME-001開始で使うWorldBorderと安全スポーン範囲を、同じ値として管理します。
 *
 * <p>観戦中に選んだ地点を中心にする設定は、開始前だけに使います。試合開始時に
 * WorldBorderへ適用され、安全地点探索も同じ中心・辺長を参照します。</p>
 */
public final class EventWorldBorderSettings {
    public static final int MINIMUM_SIZE = 16;
    public static final int MAXIMUM_SIZE = 5_999_984;

    private static MinecraftServer boundServer;
    private static EventWorldBorderSettings current;

    private SharedSurvivalEventConfig config = SharedSurvivalEventConfig.defaults();

    private EventWorldBorderSettings() {
    }

    /** 同じ稼働サーバーで共有する設定を取得します。 */
    public static synchronized EventWorldBorderSettings forServer(MinecraftServer server) {
        Objects.requireNonNull(server, "server");
        if (boundServer == null) {
            boundServer = server;
            current = new EventWorldBorderSettings();
        } else if (boundServer != server) {
            throw new IllegalStateException("別のMinecraftServerへWorldBorder設定を再利用できません");
        }
        return current;
    }

    /** サーバー停止時に古いMinecraftServer参照を破棄します。 */
    public static synchronized void clear(MinecraftServer server) {
        if (boundServer == server) {
            boundServer = null;
            current = null;
        }
    }

    /** 現在の開始用設定を返します。 */
    public synchronized SharedSurvivalEventConfig currentConfig() {
        return config;
    }

    /** 観戦者の現在ブロックを中心に、次回開始用の正方形WorldBorderを設定します。 */
    public synchronized SharedSurvivalEventConfig configureHere(
            ServerPlayerEntity spectator,
            int size
    ) {
        Objects.requireNonNull(spectator, "spectator");
        if (!spectator.isSpectator()) {
            throw new IllegalStateException("WorldBorderの中心設定はスペクテイター中だけ実行できます");
        }
        if (size < MINIMUM_SIZE || size > MAXIMUM_SIZE) {
            throw new IllegalArgumentException(
                    "WorldBorderの辺長は" + MINIMUM_SIZE + "～" + MAXIMUM_SIZE + "で指定してください"
            );
        }
        config = new SharedSurvivalEventConfig(
                spectator.getBlockX(),
                spectator.getBlockZ(),
                size,
                size
        );
        ServerWorld overworld = Objects.requireNonNull(
                spectator.getServer().getOverworld(),
                "overworld"
        );
        applyTo(overworld);
        return config;
    }

    /** 試合開始トランザクションから、現在の設定をOverworldへ適用します。 */
    public synchronized void applyTo(ServerWorld overworld) {
        Objects.requireNonNull(overworld, "overworld");
        WorldBorder border = overworld.getWorldBorder();
        border.setCenter(config.centerX(), config.centerZ());
        border.setSize(config.borderSize());
    }
}
