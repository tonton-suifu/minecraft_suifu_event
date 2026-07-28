package io.github.tontonsuifu.minecraftsuifuevent.fabric.inventory;

import io.github.tontonsuifu.minecraftsuifuevent.core.participant.ParticipantId;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupId;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.PlayerGroup;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory.GroupInventoryRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory.InventoryOperation;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory.InventorySnapshot;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory.InventoryUpdateResult;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory.SharedInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Fabricのプレイヤー操作を、グループ単位の共有在庫正本へ直列化します。
 *
 * <p>すべての公開操作はサーバーメインスレッドでだけ実行します。適用中ガードにより、
 * 正本をプレイヤーへ書き戻した処理を新しいプレイヤー操作として再取得しません。</p>
 */
public final class SharedInventoryCoordinator {
    private final MinecraftServer server;
    private final GroupRegistry groups;
    private final GroupInventoryRegistry<ItemStack> inventories;
    private final PlayerInventorySynchronizer synchronizer;
    private final Map<UUID, Long> knownRevisions = new HashMap<>();
    private final Set<UUID> applyingPlayers = new HashSet<>();
    private int applyDepth;

    public SharedInventoryCoordinator(
            MinecraftServer server,
            GroupRegistry groups,
            GroupInventoryRegistry<ItemStack> inventories
    ) {
        this(server, groups, inventories, new PlayerInventorySynchronizer());
    }

    SharedInventoryCoordinator(
            MinecraftServer server,
            GroupRegistry groups,
            GroupInventoryRegistry<ItemStack> inventories,
            PlayerInventorySynchronizer synchronizer
    ) {
        this.server = Objects.requireNonNull(server, "server");
        this.groups = Objects.requireNonNull(groups, "groups");
        this.inventories = Objects.requireNonNull(inventories, "inventories");
        this.synchronizer = Objects.requireNonNull(synchronizer, "synchronizer");
    }

    /**
     * 1回のプレイヤー操作後の通常在庫36枠を、原子的な全枠置換として確定します。
     */
    public void commitFromPlayer(ServerPlayerEntity player) {
        commitFromPlayer(player, UUID.randomUUID());
    }

    /**
     * 操作IDを指定して確定します。再送やrevision不一致時も、必ず正本を再適用します。
     */
    public void commitFromPlayer(ServerPlayerEntity player, UUID operationId) {
        assertMainThread();
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(operationId, "operationId");
        if (isApplying(player.getUuid())) {
            return;
        }

        findGroup(player.getUuid()).ifPresent(group -> {
            SharedInventory<ItemStack> inventory = inventories.inventoryOf(group.id());
            InventorySnapshot<ItemStack> current = inventory.snapshot();
            long expectedRevision = knownRevisions.getOrDefault(player.getUuid(), current.revision());
            InventoryOperation<ItemStack> operation = new InventoryOperation<>(
                    operationId,
                    expectedRevision,
                    synchronizer.readMainInventory(player)
            );
            InventoryUpdateResult<ItemStack> result = inventory.apply(operation);

            if (result.status() == InventoryUpdateResult.Status.APPLIED) {
                broadcast(group, result.snapshot());
            } else {
                // 古い画面からの操作や重複送信は受理せず、操作した本人も正本へ戻す。
                applyToPlayer(player, result.snapshot());
            }
        });
    }

    /**
     * 接続した参加者へ所属グループの正本を復元します。未登録者には何もしません。
     */
    public void restoreOnJoin(ServerPlayerEntity player) {
        assertMainThread();
        findGroup(player.getUuid()).ifPresent(group ->
                applyToPlayer(player, inventories.inventoryOf(group.id()).snapshot()));
    }

    /**
     * コンテナ以外の変化（拾得、投棄、管理者操作等）をtick終端で検出します。
     */
    public void detectFallbackChanges() {
        assertMainThread();
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            if (isApplying(player.getUuid())) {
                continue;
            }
            findGroup(player.getUuid()).ifPresent(group -> {
                InventorySnapshot<ItemStack> canonical =
                        inventories.inventoryOf(group.id()).snapshot();
                long knownRevision =
                        knownRevisions.getOrDefault(player.getUuid(), canonical.revision());
                // 同期済みrevisionで内容だけが異なる場合に限り、ローカル変化として確定する。
                if (knownRevision == canonical.revision()
                        && !synchronizer.mainInventoryEquals(player, canonical)) {
                    commitFromPlayer(player);
                } else if (knownRevision != canonical.revision()) {
                    applyToPlayer(player, canonical);
                }
            });
        }
    }

    private java.util.Optional<PlayerGroup> findGroup(UUID playerUuid) {
        return groups.findGroupByParticipant(ParticipantId.of(playerUuid));
    }

    private void broadcast(PlayerGroup group, InventorySnapshot<ItemStack> snapshot) {
        for (var member : group.members()) {
            ServerPlayerEntity online =
                    server.getPlayerManager().getPlayer(member.id().value());
            if (online != null) {
                applyToPlayer(online, snapshot);
            }
        }
    }

    private void applyToPlayer(
            ServerPlayerEntity player,
            InventorySnapshot<ItemStack> snapshot
    ) {
        UUID playerUuid = player.getUuid();
        applyingPlayers.add(playerUuid);
        applyDepth++;
        try {
            synchronizer.applySnapshot(player, snapshot);
            knownRevisions.put(playerUuid, snapshot.revision());
        } finally {
            applyDepth--;
            applyingPlayers.remove(playerUuid);
        }
    }

    private boolean isApplying(UUID playerUuid) {
        return applyDepth > 0 && applyingPlayers.contains(playerUuid);
    }

    private void assertMainThread() {
        if (!server.isOnThread()) {
            throw new IllegalStateException("共有在庫操作はサーバーメインスレッドで実行してください");
        }
    }
}
