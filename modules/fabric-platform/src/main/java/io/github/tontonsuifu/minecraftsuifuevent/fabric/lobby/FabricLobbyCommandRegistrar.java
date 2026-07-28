package io.github.tontonsuifu.minecraftsuifuevent.fabric.lobby;

import com.mojang.brigadier.Command;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.Participant;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.ParticipantId;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.lobby.SharedSurvivalLobby;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.game.EventWorldBorderSettings;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

import java.util.Objects;
import java.util.List;

/**
 * GAME-001ロビーをFabricコマンドとサーバーライフサイクルへ接続する。
 *
 * <p>{@link #register()}はMODの起動地点から一度だけ呼び出します。
 * 各サーバー起動時に空のロビーを生成し、停止時に参照を破棄します。</p>
 */
public final class FabricLobbyCommandRegistrar {
    private static boolean registered;
    /** サーバー未接続時に開始要求を拒否する既定ハンドラーです。 */
    private static final StartRequestHandler UNCONNECTED_START_HANDLER =
            request -> {
                throw new IllegalStateException("試合開始処理がまだ接続されていません。");
            };
    private static StartRequestHandler configuredStartHandler =
            UNCONNECTED_START_HANDLER;
    private static RuntimeHolder runtime;

    private FabricLobbyCommandRegistrar() {
    }

    /** Fabricイベントとコマンドを一度だけ登録する。 */
    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;
        ServerLifecycleEvents.SERVER_STARTED.register(
                FabricLobbyCommandRegistrar::onServerStarted);
        ServerLifecycleEvents.SERVER_STOPPING.register(
                FabricLobbyCommandRegistrar::onServerStopping);
        CommandRegistrationCallback.EVENT.register(
                (dispatcher, registryAccess, environment) ->
                        dispatcher.register(CommandManager.literal("event")
                                .then(CommandManager.literal("join")
                                        .executes(context ->
                                                join(context.getSource())))
                                .then(CommandManager.literal("leave")
                                        .executes(context ->
                                                leave(context.getSource())))
                                .then(CommandManager.literal("lobby")
                                        .then(CommandManager.literal("status")
                                                .executes(context ->
                                                        status(context.getSource()))))
                                .then(CommandManager.literal("admin")
                                        .requires(source ->
                                                source.hasPermissionLevel(2))
                                        .then(CommandManager.literal("lobby")
                                                .executes(context ->
                                                        adminLobby(context.getSource())))
                                        .then(CommandManager.literal("add")
                                                // "all"は個別名より先に予約語として解釈します。
                                                .then(CommandManager.literal("all")
                                                        .executes(context -> adminAddAll(
                                                                context.getSource()
                                                        )))
                                                .then(CommandManager.argument(
                                                                "player",
                                                                EntityArgumentType.player())
                                                        .executes(context -> adminAdd(
                                                                context.getSource(),
                                                                EntityArgumentType.getPlayer(
                                                                        context,
                                                                        "player"
                                                                )
                                                        )))))
                                        .then(CommandManager.literal("border")
                                                .then(CommandManager.literal("here")
                                                        .then(CommandManager.argument(
                                                                        "size",
                                                                        IntegerArgumentType.integer(
                                                                                EventWorldBorderSettings.MINIMUM_SIZE,
                                                                                EventWorldBorderSettings.MAXIMUM_SIZE
                                                                        ))
                                                                .executes(context -> adminBorderHere(
                                                                        context.getSource(),
                                                                        IntegerArgumentType.getInteger(
                                                                                context,
                                                                                "size"
                                                                        )
                                                                )))))
                                .then(CommandManager.literal("start")
                                        .requires(source ->
                                                source.hasPermissionLevel(2))
                                        .then(CommandManager.literal(
                                                        "shared-survival-reunion")
                                                .executes(context ->
                                                        start(context.getSource())))))
        );
    }

    /**
     * 後続の実開始処理を接続する。
     *
     * <p>サーバー起動後に交換した場合も、現在の参加者を維持したまま
     * そのロビーへ即時適用します。</p>
     */
    public static synchronized void installStartRequestHandler(
            StartRequestHandler startRequestHandler
    ) {
        configuredStartHandler =
                Objects.requireNonNull(startRequestHandler, "startRequestHandler");
        if (runtime != null) {
            runtime.coordinator().installStartRequestHandler(startRequestHandler);
        }
    }

    /**
     * 指定した開始ハンドラーが現在の設定そのものと一致するときだけ、未接続時の既定値へ戻します。
     *
     * <p>停止済みサーバー由来のハンドラーが、後から起動したサーバーの設定を消さないよう、
     * {@code equals} ではなく同一性で照合します。稼働中のロビー実行環境にも同じ既定値を
     * 反映します。</p>
     *
     * @param startRequestHandler 破棄を要求する開始ハンドラー
     */
    public static synchronized void clearStartRequestHandler(
            StartRequestHandler startRequestHandler
    ) {
        Objects.requireNonNull(startRequestHandler, "startRequestHandler");
        if (configuredStartHandler != startRequestHandler) {
            return;
        }
        configuredStartHandler = UNCONNECTED_START_HANDLER;
        if (runtime != null) {
            runtime.coordinator().installStartRequestHandler(
                    UNCONNECTED_START_HANDLER
            );
        }
    }

    /**
     * 終了済み試合の参加者を破棄し、次試合用の空ロビーへ交換します。
     *
     * <p>永続化チェックポイントの削除成功後に、統合ライフサイクルからだけ呼び出します。</p>
     */
    public static synchronized void resetLobby(MinecraftServer server) {
        Objects.requireNonNull(server, "server");
        if (!server.isOnThread()) {
            throw new IllegalStateException(
                    "ロビーのリセットはサーバーのメインスレッドで実行してください。"
            );
        }
        if (runtime == null || runtime.server() != server) {
            throw new IllegalStateException(
                    "リセット対象サーバーのGAME-001ロビーがありません。"
            );
        }
        runtime = new RuntimeHolder(
                server,
                new LobbyCommandCoordinator(
                        new SharedSurvivalLobby(),
                        configuredStartHandler
                )
        );
    }

    private static synchronized void onServerStarted(MinecraftServer server) {
        if (runtime != null) {
            throw new IllegalStateException(
                    "GAME-001ロビーが残っているため二重初期化できません"
            );
        }
        runtime = new RuntimeHolder(
                server,
                new LobbyCommandCoordinator(
                        new SharedSurvivalLobby(),
                        configuredStartHandler
                )
        );
    }

    private static synchronized void onServerStopping(MinecraftServer server) {
        if (runtime != null && runtime.server() == server) {
            runtime = null;
        }
    }

    private static synchronized int join(ServerCommandSource source) {
        LobbyCommandCoordinator coordinator = coordinator(source);
        if (coordinator == null) {
            return 0;
        }
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal(
                    "このコマンドは参加するプレイヤー本人が実行してください。"));
            return 0;
        }
        Participant participant = participantFrom(player);
        return sendResult(source, coordinator.join(participant), false);
    }

    private static synchronized int leave(ServerCommandSource source) {
        LobbyCommandCoordinator coordinator = coordinator(source);
        if (coordinator == null) {
            return 0;
        }
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal(
                    "このコマンドは退出するプレイヤー本人が実行してください。"));
            return 0;
        }
        return sendResult(
                source,
                coordinator.leave(ParticipantId.of(player.getUuid())),
                false
        );
    }

    private static synchronized int status(ServerCommandSource source) {
        LobbyCommandCoordinator coordinator = coordinator(source);
        if (coordinator == null) {
            return 0;
        }
        source.sendFeedback(
                () -> Text.literal(coordinator.statusMessage()),
                false
        );
        return Command.SINGLE_SUCCESS;
    }

    private static synchronized int adminLobby(ServerCommandSource source) {
        LobbyCommandCoordinator coordinator = coordinator(source);
        if (coordinator == null) {
            return 0;
        }
        source.sendFeedback(
                () -> Text.literal(coordinator.statusMessage()),
                false
        );
        if (coordinator.participants().isEmpty()) {
            source.sendFeedback(() -> Text.literal("参加者はいません。"), false);
            return Command.SINGLE_SUCCESS;
        }
        int index = 1;
        for (Participant participant : coordinator.participants()) {
            String line = index + ". " + participant.displayName()
                    + " (" + participant.id().value() + ")";
            source.sendFeedback(() -> Text.literal(line), false);
            index++;
        }
        return Command.SINGLE_SUCCESS;
    }

    /** OPまたはコンソールから、現在オンラインの対象プレイヤーをロビーへ追加する。 */
    private static synchronized int adminAdd(
            ServerCommandSource source,
            ServerPlayerEntity player
    ) {
        LobbyCommandCoordinator coordinator = coordinator(source);
        if (coordinator == null) {
            return 0;
        }
        return sendResult(source, coordinator.adminAdd(participantFrom(player)), false);
    }

    /** OPまたはコンソールから、現在オンラインの全プレイヤーをロビーへ一括追加する。 */
    private static synchronized int adminAddAll(ServerCommandSource source) {
        LobbyCommandCoordinator coordinator = coordinator(source);
        if (coordinator == null) {
            return 0;
        }
        return sendResult(
                source,
                coordinator.adminAddAll(onlineParticipants(source.getServer())),
                false
        );
    }

    /** スペクテイター中のOP位置を、次の試合のWorldBorder中心として保存します。 */
    private static synchronized int adminBorderHere(
            ServerCommandSource source,
            int size
    ) {
        LobbyCommandCoordinator coordinator = coordinator(source);
        if (coordinator == null) {
            return 0;
        }
        if (!coordinator.isWaitingForParticipants()) {
            source.sendError(Text.literal(
                    "試合開始後または復旧中はWorldBorderを変更できません。"
            ));
            return 0;
        }
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal(
                    "WorldBorderの中心はスペクテイター中のOPだけが設定できます。"
            ));
            return 0;
        }
        try {
            var config = EventWorldBorderSettings.forServer(source.getServer())
                    .configureHere(player, size);
            source.sendFeedback(
                    () -> Text.literal(
                            "次の試合のWorldBorderを中心 ("
                                    + config.centerX() + ", " + config.centerZ()
                                    + ")、辺長" + config.borderSize()
                                    + "へ設定しました。"
                    ),
                    true
            );
            return Command.SINGLE_SUCCESS;
        } catch (IllegalArgumentException | IllegalStateException exception) {
            source.sendError(Text.literal(exception.getMessage()));
            return 0;
        }
    }

    private static synchronized int start(ServerCommandSource source) {
        LobbyCommandCoordinator coordinator = coordinator(source);
        if (coordinator == null) {
            return 0;
        }
        return sendResult(source, coordinator.requestStart(), true);
    }

    private static LobbyCommandCoordinator coordinator(
            ServerCommandSource source
    ) {
        if (runtime == null || runtime.server() != source.getServer()) {
            source.sendError(Text.literal(
                    "GAME-001ロビーが初期化されていません。"));
            return null;
        }
        return runtime.coordinator();
    }

    private static int sendResult(
            ServerCommandSource source,
            LobbyCommandResult result,
            boolean broadcastToOps
    ) {
        if (!result.success()) {
            source.sendError(Text.literal(result.message()));
            return 0;
        }
        source.sendFeedback(
                () -> Text.literal(result.message()),
                broadcastToOps
        );
        return Command.SINGLE_SUCCESS;
    }

    /** Fabricのプレイヤー実体をロビー境界の不変参加者へ変換する。 */
    static Participant participantFrom(ServerPlayerEntity player) {
        Objects.requireNonNull(player, "player");
        return FabricLobbyParticipantFactory.fromOnlinePlayer(
                player.getUuid(),
                player.getDisplayName().getString()
        );
    }

    /** コマンド実行時点のオンラインプレイヤー一覧を参加者スナップショットへ変換する。 */
    static List<Participant> onlineParticipants(MinecraftServer server) {
        Objects.requireNonNull(server, "server");
        return server.getPlayerManager().getPlayerList().stream()
                .map(FabricLobbyCommandRegistrar::participantFrom)
                .toList();
    }

    private record RuntimeHolder(
            MinecraftServer server,
            LobbyCommandCoordinator coordinator
    ) {
    }
}
