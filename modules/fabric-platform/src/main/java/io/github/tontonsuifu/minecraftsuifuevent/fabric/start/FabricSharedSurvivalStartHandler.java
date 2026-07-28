package io.github.tontonsuifu.minecraftsuifuevent.fabric.start;

import io.github.tontonsuifu.minecraftsuifuevent.core.participant.Participant;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.ParticipantId;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.death.ReservedSpawnLocation;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.death.SafeSpawnDestination;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.death.SafeSpawnLocator;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.lobby.StartRequestHandler;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.game.SharedSurvivalEventConfig;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupId;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.lobby.SharedSurvivalLobby;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.lobby.SharedSurvivalStartPlan;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.start.InitializedSharedSurvivalGame;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.start.SharedSurvivalGameInitializer;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.border.WorldBorder;
import net.minecraft.world.GameRules;
import net.minecraft.text.Text;
import net.minecraft.world.GameMode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.random.RandomGenerator;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * GAME-001の新規試合開始を、事前検証と確定処理に分けて実行します。
 *
 * <p>オンライン確認・仮編成・全員分の安全地点予約が終わるまではロビーをWAITINGに
 * 保ちます。確定後に失敗した場合は、開始前の所持品と位置を可能な限り復元し、
 * 復元できなかった項目を抑制例外として管理者へ返します。</p>
 */
public final class FabricSharedSurvivalStartHandler implements StartRequestHandler {
    private static final Logger LOGGER =
            LoggerFactory.getLogger("minecraft_suifu_event/game-001-start");
    private final MinecraftServer server;
    private final SafeSpawnLocator spawnLocator;
    private final NewGameRuntimeStarter runtimeStarter;
    private final RandomGenerator random;
    private final Supplier<SharedSurvivalEventConfig> eventConfigSupplier;
    private final SharedSurvivalGameInitializer initializer =
            new SharedSurvivalGameInitializer();

    public FabricSharedSurvivalStartHandler(
            MinecraftServer server,
            SafeSpawnLocator spawnLocator,
            NewGameRuntimeStarter runtimeStarter,
            RandomGenerator random,
            SharedSurvivalEventConfig eventConfig
    ) {
        this(server, spawnLocator, runtimeStarter, random, () -> eventConfig);
    }

    /** 次回開始前に変更できるイベント範囲を参照する構築子です。 */
    public FabricSharedSurvivalStartHandler(
            MinecraftServer server,
            SafeSpawnLocator spawnLocator,
            NewGameRuntimeStarter runtimeStarter,
            RandomGenerator random,
            Supplier<SharedSurvivalEventConfig> eventConfigSupplier
    ) {
        this.server = Objects.requireNonNull(server, "server");
        this.spawnLocator = Objects.requireNonNull(spawnLocator, "spawnLocator");
        this.runtimeStarter = Objects.requireNonNull(runtimeStarter, "runtimeStarter");
        this.random = Objects.requireNonNull(random, "random");
        this.eventConfigSupplier = Objects.requireNonNull(
                eventConfigSupplier,
                "eventConfigSupplier"
        );
    }

    @Override
    public void requestStart(SharedSurvivalLobby lobby) throws Exception {
        requireMainThread();
        Objects.requireNonNull(lobby, "lobby");

        List<Participant> participantSnapshot = lobby.participants();
        Map<ParticipantId, ServerPlayerEntity> onlinePlayers =
                resolveOnlinePlayers(participantSnapshot);
        SharedSurvivalStartPlan plan = lobby.prepareStart(random);
        ServerWorld overworld = requireOverworld();
        WorldStartSnapshot worldSnapshot = WorldStartSnapshot.capture(overworld);
        Map<ParticipantId, SafeSpawnDestination> destinations;
        try {
            // 探索自体もイベント範囲と現在のWorldBorderの交差で行わせます。
            configureEventWorld(overworld);
            destinations = reserveAllDestinations(plan, onlinePlayers);
        } catch (Exception | Error failure) {
            try {
                worldSnapshot.restore(overworld);
            } catch (RuntimeException rollbackFailure) {
                failure.addSuppressed(rollbackFailure);
            }
            throw failure;
        }

        boolean committed = false;
        GroupRegistry startedGroups = null;
        List<PlayerStartSnapshot> snapshots = List.of();
        try {
            // 失敗し得る探索を全て終えてから、同じGroupRegistryをロビーの正本にします。
            GroupRegistry committedGroups = lobby.commitStart(plan);
            committed = true;
            if (committedGroups != plan.groups()) {
                throw new StartOperationException("仮編成と確定グループの正本が一致しません");
            }

            InitializedSharedSurvivalGame<ItemStack> game = initializer.initialize(
                    lobby,
                    new ItemStack(Items.COOKED_BEEF, 64),
                    ItemStack::copy
            );
            snapshots = captureSnapshots(onlinePlayers);
            initializePlayers(onlinePlayers, destinations);
            NewGameRuntimeStartResult runtimeResult = Objects.requireNonNull(
                    runtimeStarter.start(game),
                    "runtimeStarter result"
            );
            switch (runtimeResult.status()) {
                case STARTED -> {
                    startedGroups = game.groups();
                }
                case EMPTY_FAILURE -> throw resultFailure(runtimeResult);
                case RECOVERING_FAILURE -> throw new RecoveryRequiredStartException(
                        "初回保存後の有効化に失敗しました。新しく開始せず、"
                                + "/event resumeで復旧してください: "
                                + runtimeResult.message(),
                        runtimeResult.cause().orElse(null)
                );
            }
        } catch (Exception | Error failure) {
            if (failure instanceof RecoveryRequiredStartException recoveryFailure) {
                // 保存済み正本があるため、ロビーと初期配置を維持して復旧を待ちます。
                throw recoveryFailure;
            }
            StartOperationException wrapped = new StartOperationException(
                    "試合開始に失敗したため、プレイヤー状態を開始前へ戻しました",
                    failure
            );
            rollback(snapshots, overworld, worldSnapshot, wrapped);
            if (committed) {
                cancelStart(lobby, plan, wrapped);
            }
            throw wrapped;
        }
        GroupRegistry notificationGroups = Objects.requireNonNull(
                startedGroups,
                "startedGroups"
        );
        runPostStartNotification(() ->
                applyPostStartPlayerState(notificationGroups, onlinePlayers));
    }

    private Map<ParticipantId, ServerPlayerEntity> resolveOnlinePlayers(
            List<Participant> participants
    ) throws StartOperationException {
        Map<ParticipantId, ServerPlayerEntity> result = new LinkedHashMap<>();
        List<String> offlineNames = new ArrayList<>();
        for (Participant participant : participants) {
            ServerPlayerEntity player =
                    server.getPlayerManager().getPlayer(participant.id().value());
            if (player == null) {
                offlineNames.add(participant.displayName());
            } else {
                result.put(participant.id(), player);
            }
        }
        if (!offlineNames.isEmpty()) {
            throw new StartOperationException(
                    offlinePlayersMessage(offlineNames)
            );
        }
        return result;
    }

    private Map<ParticipantId, SafeSpawnDestination> reserveAllDestinations(
            SharedSurvivalStartPlan plan,
            Map<ParticipantId, ServerPlayerEntity> players
    ) throws StartOperationException {
        UUID transactionId = UUID.randomUUID();
        Set<ReservedSpawnLocation> reservations = new LinkedHashSet<>();
        Map<ParticipantId, SafeSpawnDestination> result = new LinkedHashMap<>();
        for (Participant participant : plan.participants()) {
            GroupId groupId = plan.groups().findGroupId(participant.id())
                    .orElseThrow(() -> new StartOperationException(
                            "仮編成に所属しない参加者がいます: " + participant.displayName()
                    ));
            ServerPlayerEntity player = Objects.requireNonNull(
                    players.get(participant.id()),
                    "prevalidated online player"
            );
            SafeSpawnDestination destination = spawnLocator.locate(
                    player,
                    groupId,
                    transactionId,
                    Set.copyOf(reservations)
            ).orElseThrow(() -> new StartOperationException(
                    "安全な開始地点を確保できませんでした: " + participant.displayName()
            ));
            if (!reservations.add(destination.reservation())) {
                throw new StartOperationException(
                        "開始地点が重複しました: " + participant.displayName()
                );
            }
            result.put(participant.id(), destination);
        }
        return result;
    }

    private static List<PlayerStartSnapshot> captureSnapshots(
            Map<ParticipantId, ServerPlayerEntity> players
    ) {
        return players.values().stream()
                .map(PlayerStartSnapshot::capture)
                .toList();
    }

    private static void initializePlayers(
            Map<ParticipantId, ServerPlayerEntity> players,
            Map<ParticipantId, SafeSpawnDestination> destinations
    ) throws StartOperationException {
        for (Map.Entry<ParticipantId, ServerPlayerEntity> entry : players.entrySet()) {
            ServerPlayerEntity player = entry.getValue();
            SafeSpawnDestination destination = Objects.requireNonNull(
                    destinations.get(entry.getKey()),
                    "reserved destination"
            );
            player.getInventory().clear();
            player.getInventory().markDirty();
            player.playerScreenHandler.sendContentUpdates();
            if (player.currentScreenHandler != player.playerScreenHandler) {
                player.currentScreenHandler.sendContentUpdates();
            }

            Vec3d centered = Vec3d.ofBottomCenter(destination.feetPosition());
            boolean teleported = player.teleport(
                    destination.world(),
                    centered.x,
                    centered.y,
                    centered.z,
                    Set.of(),
                    destination.yaw(),
                    destination.pitch(),
                    true
            );
            if (!teleported) {
                throw new StartOperationException(
                        "開始地点へテレポートできませんでした: "
                                + player.getGameProfile().getName()
                );
            }
        }
    }

    private static void rollback(
            List<PlayerStartSnapshot> snapshots,
            ServerWorld world,
            WorldStartSnapshot worldSnapshot,
            StartOperationException failure
    ) {
        for (PlayerStartSnapshot snapshot : snapshots) {
            try {
                snapshot.restore();
            } catch (RuntimeException rollbackFailure) {
                failure.addSuppressed(rollbackFailure);
            }
        }
        try {
            worldSnapshot.restore(world);
        } catch (RuntimeException rollbackFailure) {
            failure.addSuppressed(rollbackFailure);
        }
    }

    private static StartOperationException resultFailure(
            NewGameRuntimeStartResult result
    ) {
        return new StartOperationException(
                "初回保存前に開始できませんでした。再試行できます: " + result.message(),
                result.cause().orElse(null)
        );
    }

    private static void cancelStart(
            SharedSurvivalLobby lobby,
            SharedSurvivalStartPlan plan,
            StartOperationException failure
    ) {
        try {
            lobby.cancelCommittedStart(plan);
        } catch (RuntimeException cancelFailure) {
            failure.addSuppressed(cancelFailure);
        }
    }

    private ServerWorld requireOverworld() throws StartOperationException {
        ServerWorld overworld = server.getOverworld();
        if (overworld == null) {
            throw new StartOperationException("オーバーワールドを取得できません");
        }
        return overworld;
    }

    private void configureEventWorld(ServerWorld world) {
        SharedSurvivalEventConfig eventConfig = Objects.requireNonNull(
                eventConfigSupplier.get(),
                "eventConfigSupplier returned null"
        );
        WorldBorder border = world.getWorldBorder();
        border.setCenter(eventConfig.centerX(), eventConfig.centerZ());
        border.setSize(eventConfig.borderSize());
        world.getGameRules().get(GameRules.KEEP_INVENTORY).set(true, server);
    }

    private static void applyPostStartPlayerState(
            GroupRegistry groups,
            Map<ParticipantId, ServerPlayerEntity> players
    ) {
        players.forEach((participantId, player) -> {
            int size = groups.findGroupByParticipant(participantId)
                    .orElseThrow()
                    .members()
                    .size();
            boolean operator = player.getServer()
                    .getPlayerManager()
                    .isOperator(player.getGameProfile());
            if (shouldForceSurvival(operator)) {
                player.changeGameMode(GameMode.SURVIVAL);
            }
            player.sendMessage(Text.literal(groupSizeMessage(size)), false);
        });
    }

    static boolean shouldForceSurvival(boolean operator) {
        return !operator;
    }

    static String groupSizeMessage(int groupSize) {
        if (groupSize != 2 && groupSize != 3) {
            throw new IllegalArgumentException("グループ人数は2人または3人です。");
        }
        return "あなたは" + groupSize + "人グループです。";
    }

    /**
     * 開始確定後の案内失敗を開始トランザクションへ逆流させません。
     */
    static void runPostStartNotification(Runnable notification) {
        Objects.requireNonNull(notification, "notification");
        try {
            notification.run();
        } catch (RuntimeException failure) {
            LOGGER.warn(
                    "試合開始は確定しましたが、グループ人数通知の一部に失敗しました。",
                    failure
            );
        }
    }

    static String offlinePlayersMessage(List<String> offlineNames) {
        Objects.requireNonNull(offlineNames, "offlineNames");
        return "未接続の参加者がいるため開始できません: "
                + String.join(", ", List.copyOf(offlineNames));
    }

    private void requireMainThread() {
        if (!server.isOnThread()) {
            throw new IllegalStateException(
                    "試合開始処理はサーバーのメインスレッドで実行してください"
            );
        }
    }

    private record BorderSnapshot(double centerX, double centerZ, double size) {
        static BorderSnapshot capture(WorldBorder border) {
            return new BorderSnapshot(
                    border.getCenterX(),
                    border.getCenterZ(),
                    border.getSize()
            );
        }

        void restore(WorldBorder border) {
            border.setCenter(centerX, centerZ);
            border.setSize(size);
        }
    }

    private record WorldStartSnapshot(
            BorderSnapshot border,
            boolean keepInventory
    ) {
        static WorldStartSnapshot capture(ServerWorld world) {
            return new WorldStartSnapshot(
                    BorderSnapshot.capture(world.getWorldBorder()),
                    world.getGameRules().getBoolean(GameRules.KEEP_INVENTORY)
            );
        }

        void restore(ServerWorld world) {
            border.restore(world.getWorldBorder());
            world.getGameRules().get(GameRules.KEEP_INVENTORY)
                    .set(keepInventory, world.getServer());
        }
    }

    private static final class RecoveryRequiredStartException
            extends StartOperationException {
        private RecoveryRequiredStartException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
