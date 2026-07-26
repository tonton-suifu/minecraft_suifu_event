package io.github.tontonsuifu.minecraftsuifuevent.fabric.recovery;

import com.mojang.brigadier.Command;
import io.github.tontonsuifu.minecraftsuifuevent.core.persistence.AtomicCheckpointStore;
import io.github.tontonsuifu.minecraftsuifuevent.core.recovery.CheckpointCoordinator;
import io.github.tontonsuifu.minecraftsuifuevent.core.time.SystemGameClock;
import io.github.tontonsuifu.minecraftsuifuevent.core.admin.AdminView;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.persistence.SharedSurvivalCheckpointNbtCodec;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.recovery.SharedSurvivalCheckpoint;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.Text;
import net.minecraft.util.WorldSavePath;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Objects;

/**
 * Fabricの起動・停止・tick・管理者コマンドを復旧制御へ接続します。
 *
 * <p>実ゲームランタイムはゲーム側が
 * {@link #installActivation(RecoveryActivation)}と
 * {@link #installSnapshotSupplier(CheckpointSnapshotSupplier)}を明示的に設定します。
 * GAME-001では{@link SharedSurvivalRecoveryBootstrap}が起動時に設定し、
 * 未設定の場合だけ{@code /event resume}を安全側で拒否します。</p>
 */
public final class FabricRecoveryRegistrar {
    private static final Logger LOGGER =
            LoggerFactory.getLogger("minecraft_suifu_event/recovery");
    private static final String CHECKPOINT_DIRECTORY = "minecraft_suifu_event";
    private static final String CHECKPOINT_FILE = "game-001-checkpoint.dat";

    private static boolean registered;
    private static RecoveryActivation<ItemStack> configuredActivation;
    private static CheckpointSnapshotSupplier<ItemStack> configuredSnapshotSupplier;
    private static RuntimeHolder runtime;
    private static String lastLoggedError;

    private FabricRecoveryRegistrar() {
    }

    /** Fabricイベントを一度だけ登録します。 */
    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;
        ServerLifecycleEvents.SERVER_STARTED.register(FabricRecoveryRegistrar::onServerStarted);
        ServerLifecycleEvents.SERVER_STOPPING.register(FabricRecoveryRegistrar::onServerStopping);
        ServerTickEvents.END_SERVER_TICK.register(FabricRecoveryRegistrar::onEndServerTick);
        CommandRegistrationCallback.EVENT.register(
                (dispatcher, registryAccess, environment) ->
                        dispatcher.register(CommandManager.literal("event")
                                .then(CommandManager.literal("resume")
                                        .requires(source -> source.hasPermissionLevel(2))
                                        .executes(context -> resume(context.getSource())))
                                .then(CommandManager.literal("status")
                                        .requires(source -> source.hasPermissionLevel(2))
                                        .executes(context -> status(context.getSource())))
                                .then(CommandManager.literal("admin")
                                        .requires(source -> source.hasPermissionLevel(2))
                                        .then(CommandManager.literal("groups")
                                                .executes(context ->
                                                        groups(context.getSource())))))
        );
    }

    /**
     * 復元した正本を実ゲームランタイムへ接続する処理を設定します。
     * サーバー起動後に呼ぶ場合は、サーバーメインスレッドから呼んでください。
     */
    public static synchronized void installActivation(
            RecoveryActivation<ItemStack> activation
    ) {
        configuredActivation = Objects.requireNonNull(activation, "activation");
        if (runtime != null) {
            runtime.controller().installActivation(activation);
        }
    }

    /**
     * 定期保存と正常停止時保存に使うスナップショット取得処理を設定します。
     * サーバー起動後に呼ぶ場合は、サーバーメインスレッドから呼んでください。
     */
    public static synchronized void installSnapshotSupplier(
            CheckpointSnapshotSupplier<ItemStack> snapshotSupplier
    ) {
        configuredSnapshotSupplier =
                Objects.requireNonNull(snapshotSupplier, "snapshotSupplier");
        if (runtime != null) {
            runtime.controller().installSnapshotSupplier(snapshotSupplier);
        }
    }

    /**
     * 指定したゲームランタイムのバインディングだけを解除します。
     *
     * <p>別サーバー向けに新しいバインディングへ交換済みの場合は何もしません。
     * サーバー停止時に古いMinecraftServer参照をstaticフィールドへ残さないための
     * ライフサイクルAPIです。</p>
     */
    static synchronized void clearRuntimeBindings(
            RecoveryActivation<ItemStack> activation,
            CheckpointSnapshotSupplier<ItemStack> snapshotSupplier
    ) {
        if (configuredActivation == activation) {
            configuredActivation = null;
        }
        if (configuredSnapshotSupplier == snapshotSupplier) {
            configuredSnapshotSupplier = null;
        }
    }

    private static synchronized void onServerStarted(MinecraftServer server) {
        if (runtime != null) {
            LOGGER.error("復旧ランタイムが残っているため、二重初期化を拒否しました。");
            return;
        }

        Path checkpointPath = server.getSavePath(WorldSavePath.ROOT)
                .resolve(CHECKPOINT_DIRECTORY)
                .resolve(CHECKPOINT_FILE);
        CheckpointCoordinator<SharedSurvivalCheckpoint<ItemStack>> coordinator =
                new CheckpointCoordinator<>(
                        new AtomicCheckpointStore(checkpointPath),
                        new SharedSurvivalCheckpointNbtCodec(server.getRegistryManager())
                );
        RecoveryController<ItemStack> controller = new RecoveryController<>(
                coordinator,
                new SystemGameClock(),
                () -> LOGGER.info("復旧試合の制限時間が終了しました。")
        );
        runtime = new RuntimeHolder(server, coordinator, controller);
        if (configuredActivation != null) {
            controller.installActivation(configuredActivation);
        }
        if (configuredSnapshotSupplier != null) {
            controller.installSnapshotSupplier(configuredSnapshotSupplier);
        }
        controller.initialize();
        logStartupStatus(controller);
    }

    private static synchronized void onEndServerTick(MinecraftServer server) {
        if (runtime == null || runtime.server() != server) {
            return;
        }
        runtime.controller().endServerTick();
        logNewError(runtime.controller());
    }

    private static synchronized void onServerStopping(MinecraftServer server) {
        if (runtime == null || runtime.server() != server) {
            return;
        }
        runtime.controller().stopAndSave();
        logNewError(runtime.controller());
        runtime.coordinator().close();
        runtime = null;
        lastLoggedError = null;
    }

    private static synchronized int resume(ServerCommandSource source) {
        if (runtime == null || runtime.server() != source.getServer()) {
            source.sendError(Text.literal(
                    "復旧ランタイムが初期化されていないため再開できません。"
            ));
            return 0;
        }

        RecoveryCommandResult result = runtime.controller().resume();
        if (result.success()) {
            source.sendFeedback(() -> Text.literal(result.message()), true);
            LOGGER.info(result.message());
            return Command.SINGLE_SUCCESS;
        }
        source.sendError(Text.literal(result.message()));
        logNewError(runtime.controller());
        return 0;
    }

    private static synchronized int status(ServerCommandSource source) {
        if (runtime == null || runtime.server() != source.getServer()) {
            source.sendError(Text.literal(
                    "復旧ランタイムが初期化されていません。"
            ));
            return 0;
        }
        RecoveryController<ItemStack> controller = runtime.controller();
        StringBuilder message = new StringBuilder(
                "GAME-001状態: " + controller.status()
        );
        controller.timer().ifPresent(timer -> {
            Duration remaining = timer.remaining();
            long seconds = remaining.toSeconds();
            message.append(" / 残り ")
                    .append(seconds / 60)
                    .append("分")
                    .append(seconds % 60)
                    .append("秒");
        });
        controller.errorMessage().ifPresent(error ->
                message.append(" / エラー: ").append(error)
        );
        source.sendFeedback(() -> Text.literal(message.toString()), false);
        return Command.SINGLE_SUCCESS;
    }

    private static synchronized int groups(ServerCommandSource source) {
        AdminView view = SharedSurvivalRecoveryBootstrap.currentAdminView()
                .orElse(null);
        if (view == null) {
            source.sendError(Text.literal(
                    "グループ正本はまだ有効化されていません。復旧試合では /event resume 後に確認できます。"
            ));
            return 0;
        }
        source.sendFeedback(() -> Text.literal(view.title()), false);
        for (String line : view.lines()) {
            source.sendFeedback(() -> Text.literal(line), false);
        }
        return Command.SINGLE_SUCCESS;
    }

    private static void logStartupStatus(RecoveryController<ItemStack> controller) {
        switch (controller.status()) {
            case EMPTY -> LOGGER.info(
                    "GAME-001のチェックポイントはありません。通常の開始待機です。"
            );
            case RECOVERING -> LOGGER.warn(
                    "GAME-001を復旧待機状態で読み込みました。管理者の /event resume を待ちます。"
            );
            case CORRUPTED -> LOGGER.error(
                    "GAME-001のチェックポイントを信用できないため復旧を停止しました: {}",
                    controller.errorMessage().orElse("原因不明")
            );
            case RUNNING -> throw new IllegalStateException(
                    "起動直後にRUNNINGへ自動遷移してはいけません"
            );
        }
    }

    private static void logNewError(RecoveryController<ItemStack> controller) {
        String current = controller.errorMessage().orElse(null);
        if (current != null && !current.equals(lastLoggedError)) {
            LOGGER.error(current);
        }
        lastLoggedError = current;
    }

    private record RuntimeHolder(
            MinecraftServer server,
            CheckpointCoordinator<SharedSurvivalCheckpoint<ItemStack>> coordinator,
            RecoveryController<ItemStack> controller
    ) {
    }
}
