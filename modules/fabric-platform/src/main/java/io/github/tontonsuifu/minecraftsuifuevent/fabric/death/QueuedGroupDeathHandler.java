package io.github.tontonsuifu.minecraftsuifuevent.fabric.death;

import io.github.tontonsuifu.minecraftsuifuevent.fabric.health.GroupDeathHandler;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.game.SharedSurvivalRuntimeContext;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupId;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.GroupDeathDirective;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.GroupHealthRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.DeathSnapshot;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.HealthCheckpoint;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.HealthSnapshot;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.PendingDeathDirective;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.RelocationCompletion;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.RelocationResult;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.SharedGroupHealth;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.recovery.RestoredSharedSurvivalState;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.PlayerGroup;
import net.minecraft.entity.Entity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.Vec3d;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * グループ死亡をtick境界で直列処理するFabric実装です。
 *
 * <p>死亡通知を受けた時点ではMinecraft Entityを変更せず、次の
 * {@link #processEndServerTick()} で伝播killを実行します。killしたプレイヤーは同じtickに
 * リスポーンさせず、さらに次のtickで復活させます。安全地点の発見とテレポートが成功した
 * 場合だけ純Java正本へ{@link RelocationCompletion}を通知します。</p>
 */
public final class QueuedGroupDeathHandler implements GroupDeathHandler {
    private final MinecraftServer server;
    private final GroupIdResolver groupIdResolver;
    private final GroupHealthRegistry healthRegistry;
    private final SafeSpawnLocator spawnLocator;
    private final DeathTransactionLedger ledger = new DeathTransactionLedger();

    public QueuedGroupDeathHandler(
            MinecraftServer server,
            GroupIdResolver groupIdResolver,
            GroupHealthRegistry healthRegistry,
            SafeSpawnLocator spawnLocator
    ) {
        this.server = Objects.requireNonNull(server, "server");
        this.groupIdResolver = Objects.requireNonNull(groupIdResolver, "groupIdResolver");
        this.healthRegistry = Objects.requireNonNull(healthRegistry, "healthRegistry");
        this.spawnLocator = Objects.requireNonNull(spawnLocator, "spawnLocator");
    }

    /**
     * 指示を重複排除してキューへ登録します。死亡元本人は再kill対象にしません。
     */
    @Override
    public void handleConfirmedDeath(GroupDeathDirective directive) {
        assertMainThread();
        Objects.requireNonNull(directive, "directive");
        GroupId groupId = requireGroup(directive.sourcePlayerId());
        DeathTransactionLedger.Transaction transaction =
                ledger.transaction(groupId, directive.transactionId());
        if (transaction == null) {
            return;
        }
        transaction.enqueue(
                directive.sourcePlayerId(),
                DeathTransactionLedger.Phase.WAITING_FOR_RESPAWN
        );
        for (UUID playerId : directive.onlineMembersToKill()) {
            transaction.enqueue(playerId, DeathTransactionLedger.Phase.KILL_REQUIRED);
        }
        // offlineMembersAwaitingDeathは正本に残し、接続イベントで個別に登録する。
    }

    /**
     * 再接続した保留メンバーを、トーテムを無視するkillから始まるキューへ登録します。
     */
    @Override
    public void handlePendingDeath(
            ServerPlayerEntity player,
            PendingDeathDirective directive
    ) {
        assertMainThread();
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(directive, "directive");
        if (!player.getUuid().equals(directive.playerId())) {
            throw new IllegalArgumentException("player and pending directive UUID differ");
        }
        GroupId groupId = requireGroup(directive.playerId());
        DeathTransactionLedger.Transaction transaction =
                ledger.transaction(groupId, directive.transactionId());
        if (transaction == null) {
            return;
        }
        transaction.enqueue(
                directive.playerId(),
                player.isDead()
                        ? DeathTransactionLedger.Phase.WAITING_FOR_RESPAWN
                        : DeathTransactionLedger.Phase.KILL_REQUIRED
        );
    }

    /**
     * 1プレイヤーにつき1段階だけ進め、onDeath中の再入を防ぎます。
     */
    @Override
    public void processEndServerTick() {
        assertMainThread();
        for (DeathTransactionLedger.Transaction transaction :
                ledger.pendingTransactions()) {
            processTransaction(transaction);
            boolean domainFinished = healthRegistry.healthOf(transaction.groupId)
                    .snapshot()
                    .death()
                    .isEmpty();
            ledger.completeIfDomainFinished(transaction.transactionId, domainFinished);
        }
    }

    /** テストおよび運用監視向けに、処理待ち人数を返します。 */
    public int pendingPlayerCount() {
        assertMainThread();
        return ledger.pendingTransactions().stream()
                .mapToInt(transaction -> transaction.players.size())
                .sum();
    }

    /**
     * 復旧済みのゲーム正本から、進行中のグループ死亡をキューへ一括復元します。
     *
     * <p>GroupRegistryとDeathSnapshotのメンバーが完全一致しない場合は、別グループを
     * killする危険があるため復旧全体を失敗させます。未接続者はキューに保持し、
     * 接続後のtickで処理します。同じ状態を複数回渡しても重複登録されません。</p>
     *
     * @param restored 検証済みチェックポイントから復元した試合状態
     */
    public void restorePendingDeaths(RestoredSharedSurvivalState<?> restored) {
        assertMainThread();
        Objects.requireNonNull(restored, "restored");
        restorePendingDeaths(restored.groups(), restored.health());
    }

    /**
     * activation用コンテキストから進行中の死亡キューを復元します。
     *
     * <p>コンテキストとhandlerが同じ共有体力正本を参照していることも検証します。</p>
     */
    public void restorePendingDeaths(SharedSurvivalRuntimeContext context) {
        assertMainThread();
        Objects.requireNonNull(context, "context");
        if (context.health() != healthRegistry) {
            throw new IllegalArgumentException(
                    "runtime context and handler must share the same health registry"
            );
        }
        restorePendingDeaths(context.groups(), context.health());
    }

    /**
     * activation失敗、停止、リセット時に未処理キューを破棄します。
     *
     * <p>共有体力正本の死亡待ちは変更しないため、再activation時に再構築できます。</p>
     */
    public void clearPendingDeaths() {
        assertMainThread();
        ledger.clear();
    }

    private void restorePendingDeaths(
            GroupRegistry groups,
            GroupHealthRegistry restoredHealth
    ) {
        if (restoredHealth != healthRegistry) {
            throw new IllegalArgumentException(
                    "restored state and handler must share the same health registry"
            );
        }

        List<DeathQueueRecoveryPlan> plans = new ArrayList<>();
        Map<GroupId, HealthCheckpoint> healthCheckpoints =
                healthRegistry.checkpoints();
        Set<GroupId> registeredGroupIds = groups.groups().stream()
                .map(PlayerGroup::id)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        if (!healthCheckpoints.keySet().equals(registeredGroupIds)) {
            throw new IllegalArgumentException(
                    "health registry groups do not exactly match group registry"
            );
        }
        for (PlayerGroup group : groups.groups()) {
            Optional<DeathSnapshot> death =
                    healthCheckpoints.get(group.id()).death();
            if (death.isEmpty()) {
                continue;
            }

            Set<UUID> members = group.members().stream()
                    .map(member -> member.id().value())
                    .collect(java.util.stream.Collectors.toUnmodifiableSet());
            Map<UUID, DeathQueueRecoveryPlan.PlayerPresence> presences =
                    new LinkedHashMap<>();
            for (UUID playerId : members) {
                ServerPlayerEntity player =
                        server.getPlayerManager().getPlayer(playerId);
                if (player == null) {
                    presences.put(
                            playerId,
                            DeathQueueRecoveryPlan.PlayerPresence.OFFLINE
                    );
                } else if (player.isDead() || player.isRemoved()) {
                    presences.put(playerId, DeathQueueRecoveryPlan.PlayerPresence.DEAD);
                } else {
                    presences.put(
                            playerId,
                            DeathQueueRecoveryPlan.PlayerPresence.ONLINE_ALIVE
                    );
                }
            }
            plans.add(DeathQueueRecoveryPlan.create(
                    group.id(),
                    members,
                    death.orElseThrow(),
                    presences
            ));
        }
        ledger.restoreAll(plans);
    }

    private void processTransaction(DeathTransactionLedger.Transaction transaction) {
        for (DeathTransactionLedger.Player pending :
                List.copyOf(transaction.players.values())) {
            ServerPlayerEntity player =
                    server.getPlayerManager().getPlayer(pending.playerId);
            if (player == null) {
                // 切断中は正本のpendingを維持する。
                continue;
            }

            switch (pending.phase) {
                case KILL_REQUIRED -> {
                    player.kill(player.getServerWorld());
                    pending.phase = DeathTransactionLedger.Phase.WAITING_FOR_RESPAWN;
                }
                case WAITING_FOR_RESPAWN -> {
                    if (player.isDead() || player.isRemoved()) {
                        server.getPlayerManager().respawnPlayer(
                                player,
                                false,
                                Entity.RemovalReason.KILLED
                        );
                    }
                    pending.phase = DeathTransactionLedger.Phase.RELOCATION_REQUIRED;
                }
                case RELOCATION_REQUIRED ->
                        tryRelocateAndComplete(transaction, pending);
            }
        }
    }

    private void tryRelocateAndComplete(
            DeathTransactionLedger.Transaction transaction,
            DeathTransactionLedger.Player pending
    ) {
        ServerPlayerEntity player =
                server.getPlayerManager().getPlayer(pending.playerId);
        if (player == null) {
            return;
        }

        Optional<SafeSpawnDestination> located = spawnLocator.locate(
                player,
                transaction.groupId,
                transaction.transactionId,
                Set.copyOf(transaction.reservedLocations)
        );
        if (located.isEmpty()) {
            return;
        }
        SafeSpawnDestination destination = located.orElseThrow();
        Vec3d centered = Vec3d.ofBottomCenter(destination.feetPosition());
        if (!destination.world().getWorldBorder().contains(centered)) {
            return;
        }
        if (transaction.reservedLocations.contains(destination.reservation())) {
            return;
        }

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
            return;
        }

        SharedGroupHealth health = healthRegistry.healthOf(transaction.groupId);
        HealthSnapshot snapshot = health.snapshot();
        RelocationResult result = health.completeRelocation(new RelocationCompletion(
                completionOperationId(transaction.transactionId, pending.playerId),
                snapshot.revision(),
                transaction.transactionId,
                pending.playerId
        ));
        switch (result.status()) {
            case RECORDED, GROUP_RESTORED, DUPLICATE -> {
                transaction.reservedLocations.add(destination.reservation());
                transaction.players.remove(pending.playerId);
            }
            case REVISION_MISMATCH, NO_DEATH_IN_PROGRESS,
                    TRANSACTION_MISMATCH, PLAYER_NOT_PENDING -> {
                // 正本が受理しなければpendingを消さず、管理層が状態を確認できるようにする。
            }
        }
    }

    private GroupId requireGroup(UUID playerId) {
        return groupIdResolver.findGroup(playerId).orElseThrow(() ->
                new IllegalStateException("group not found for player " + playerId));
    }

    private static UUID completionOperationId(UUID transactionId, UUID playerId) {
        String value = transactionId + ":relocation:" + playerId;
        return UUID.nameUUIDFromBytes(value.getBytes(StandardCharsets.UTF_8));
    }

    private void assertMainThread() {
        if (!server.isOnThread()) {
            throw new IllegalStateException(
                    "グループ死亡処理はサーバーのメインスレッドで実行してください"
            );
        }
    }

}
