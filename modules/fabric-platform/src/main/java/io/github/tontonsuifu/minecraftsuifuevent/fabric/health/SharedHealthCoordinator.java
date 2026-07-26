package io.github.tontonsuifu.minecraftsuifuevent.fabric.health;

import io.github.tontonsuifu.minecraftsuifuevent.core.participant.ParticipantId;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.PlayerGroup;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.DeathConfirmation;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.DeathConfirmationResult;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.GroupHealthRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.HealthChangeOperation;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.HealthSnapshot;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.HealthSynchronizationGuard;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.HealthUpdateResult;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.SharedGroupHealth;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * バニラで確定した通常体力の差分を、グループ共有体力正本へ直列に反映します。
 *
 * <p>FabricのイベントとMixinはサーバーメインスレッドからこのクラスを呼びます。
 * 正本の書き戻し中に発生するsetHealth通知はガードで無視し、同じ差分を二重適用
 * しません。</p>
 */
public final class SharedHealthCoordinator {
    private static final double CHANGE_EPSILON = 0.000_1;

    private final MinecraftServer server;
    private final GroupRegistry groups;
    private final GroupHealthRegistry healthRegistry;
    private final PlayerHealthSynchronizer synchronizer;
    private final GroupDeathHandler deathHandler;
    private final HealthSynchronizationGuard synchronizationGuard =
            new HealthSynchronizationGuard();

    public SharedHealthCoordinator(
            MinecraftServer server,
            GroupRegistry groups,
            GroupHealthRegistry healthRegistry,
            GroupDeathHandler deathHandler
    ) {
        this(
                server,
                groups,
                healthRegistry,
                deathHandler,
                new PlayerHealthSynchronizer()
        );
    }

    SharedHealthCoordinator(
            MinecraftServer server,
            GroupRegistry groups,
            GroupHealthRegistry healthRegistry,
            GroupDeathHandler deathHandler,
            PlayerHealthSynchronizer synchronizer
    ) {
        this.server = Objects.requireNonNull(server, "server");
        this.groups = Objects.requireNonNull(groups, "groups");
        this.healthRegistry = Objects.requireNonNull(healthRegistry, "healthRegistry");
        this.deathHandler = Objects.requireNonNull(deathHandler, "deathHandler");
        this.synchronizer = Objects.requireNonNull(synchronizer, "synchronizer");
    }

    /**
     * setHealth完了後の値と正本との差を、ダメージまたは回復として一度だけ反映します。
     */
    public void afterVanillaHealthChanged(ServerPlayerEntity player) {
        assertMainThread();
        Objects.requireNonNull(player, "player");
        if (synchronizationGuard.isActive()) {
            return;
        }

        findGroup(player.getUuid()).ifPresent(group -> {
            SharedGroupHealth shared = healthRegistry.healthOf(group.id());
            HealthSnapshot before = shared.snapshot();
            if (before.death().isPresent()) {
                return;
            }

            double actual = synchronizer.readCurrentHealth(player);
            double difference = actual - before.health();
            if (Math.abs(difference) <= CHANGE_EPSILON) {
                return;
            }

            HealthChangeOperation.Type type = difference < 0.0
                    ? HealthChangeOperation.Type.DAMAGE
                    : HealthChangeOperation.Type.HEAL;
            HealthUpdateResult result = shared.apply(new HealthChangeOperation(
                    UUID.randomUUID(),
                    before.revision(),
                    player.getUuid(),
                    type,
                    Math.abs(difference)
            ));
            if (result.status() == HealthUpdateResult.Status.APPLIED) {
                // 0体力は直後のonDeathで確定させ、他メンバーは死亡指示で処理する。
                if (result.snapshot().health() > SharedGroupHealth.MIN_HEALTH) {
                    broadcast(group, result.snapshot());
                }
            } else {
                repairPlayer(player, result.snapshot());
            }
        });
    }

    /**
     * トーテム判定などを終えてonDeathへ到達した死亡だけをグループ死亡へ確定します。
     */
    public void afterDeathConfirmed(ServerPlayerEntity deceased) {
        assertMainThread();
        Objects.requireNonNull(deceased, "deceased");
        if (synchronizationGuard.isActive()) {
            return;
        }

        findGroup(deceased.getUuid()).ifPresent(group -> {
            SharedGroupHealth shared = healthRegistry.healthOf(group.id());
            HealthSnapshot snapshot = shared.snapshot();
            DeathConfirmationResult result = shared.confirmDeath(
                    new DeathConfirmation(
                            UUID.randomUUID(),
                            snapshot.revision(),
                            deceased.getUuid()
                    ),
                    memberIds(group),
                    onlineMemberIds(group)
            );
            result.directive().ifPresent(deathHandler::handleConfirmedDeath);
        });
    }

    /**
     * 再接続時に保留死亡を優先し、なければ通常体力正本を復元します。
     */
    public void restoreOnJoin(ServerPlayerEntity player) {
        assertMainThread();
        Objects.requireNonNull(player, "player");
        findGroup(player.getUuid()).ifPresent(group -> {
            SharedGroupHealth shared = healthRegistry.healthOf(group.id());
            shared.pendingDeathFor(player.getUuid()).ifPresentOrElse(
                    pending -> deathHandler.handlePendingDeath(player, pending),
                    () -> repairPlayer(player, shared.snapshot())
            );
        });
    }

    /** インストール時点でオンラインの参加者へ正本を配信します。 */
    public void synchronizeOnlinePlayers() {
        assertMainThread();
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            restoreOnJoin(player);
        }
    }

    /**
     * onDeathの呼び出しスタックを抜けたtick終端で、死亡キューを1段階進めます。
     */
    public void processEndServerTick() {
        assertMainThread();
        deathHandler.processEndServerTick();
    }

    private void broadcast(PlayerGroup group, HealthSnapshot snapshot) {
        for (var member : group.members()) {
            ServerPlayerEntity online =
                    server.getPlayerManager().getPlayer(member.id().value());
            if (online != null) {
                repairPlayer(online, snapshot);
            }
        }
    }

    private void repairPlayer(ServerPlayerEntity player, HealthSnapshot snapshot) {
        if (snapshot.death().isPresent()) {
            return;
        }
        try (HealthSynchronizationGuard.EnterResult entered =
                     synchronizationGuard.tryEnter()) {
            if (entered.entered()) {
                synchronizer.applySnapshot(player, snapshot);
            }
        }
    }

    private Optional<PlayerGroup> findGroup(UUID playerUuid) {
        return groups.findGroupByParticipant(ParticipantId.of(playerUuid));
    }

    private Set<UUID> memberIds(PlayerGroup group) {
        Set<UUID> result = new LinkedHashSet<>();
        group.members().forEach(member -> result.add(member.id().value()));
        return Set.copyOf(result);
    }

    private Set<UUID> onlineMemberIds(PlayerGroup group) {
        Set<UUID> result = new LinkedHashSet<>();
        group.members().forEach(member -> {
            if (server.getPlayerManager().getPlayer(member.id().value()) != null) {
                result.add(member.id().value());
            }
        });
        return Set.copyOf(result);
    }

    private void assertMainThread() {
        if (!server.isOnThread()) {
            throw new IllegalStateException(
                    "共有体力操作はサーバーのメインスレッドで実行してください"
            );
        }
    }
}
