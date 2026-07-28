package io.github.tontonsuifu.minecraftsuifuevent.fabric.spawn;

import io.github.tontonsuifu.minecraftsuifuevent.fabric.death.ReservedSpawnLocation;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.death.SafeSpawnDestination;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.death.SafeSpawnLocator;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupId;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;

import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.random.RandomGenerator;
import java.util.function.Supplier;

/**
 * Minecraft 1.21.4のワールド情報を使って安全な再配置先を有限探索します。
 *
 * <p>候補が尽きた場合は{@link Optional#empty()}を返します。スポーン地点や現在地など、
 * 安全性を検査していない座標へフォールバックすることはありません。</p>
 */
public final class RandomSafeSpawnLocator implements SafeSpawnLocator {
    private final SpawnWorldProvider worldProvider;
    private final Supplier<SpawnSearchConfig> configSupplier;
    private final RandomGenerator random;

    public RandomSafeSpawnLocator(
            SpawnWorldProvider worldProvider,
            SpawnSearchConfig config,
            RandomGenerator random
    ) {
        this(worldProvider, () -> config, random);
    }

    /** 実行時に変更できるイベント範囲を参照するための構築子です。 */
    public RandomSafeSpawnLocator(
            SpawnWorldProvider worldProvider,
            Supplier<SpawnSearchConfig> configSupplier,
            RandomGenerator random
    ) {
        this.worldProvider = Objects.requireNonNull(worldProvider, "worldProvider");
        this.configSupplier = Objects.requireNonNull(configSupplier, "configSupplier");
        this.random = Objects.requireNonNull(random, "random");
    }

    @Override
    public Optional<SafeSpawnDestination> locate(
            ServerPlayerEntity player,
            GroupId groupId,
            UUID transactionId,
            Set<ReservedSpawnLocation> reservedLocations
    ) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(groupId, "groupId");
        Objects.requireNonNull(transactionId, "transactionId");
        Set<ReservedSpawnLocation> reservations =
                Set.copyOf(Objects.requireNonNull(reservedLocations, "reservedLocations"));
        SpawnSearchConfig config = Objects.requireNonNull(
                configSupplier.get(),
                "configSupplier returned null"
        );

        Optional<ServerWorld> selected =
                worldProvider.selectWorld(player, groupId, transactionId);
        if (selected.isEmpty()) {
            return Optional.empty();
        }
        ServerWorld world = Objects.requireNonNull(
                selected.orElseThrow(),
                "worldProvider returned Optional containing null"
        );
        Optional<HorizontalSearchBounds> intersection =
                HorizontalSearchBounds.intersect(config, world.getWorldBorder());
        if (intersection.isEmpty()) {
            return Optional.empty();
        }
        HorizontalSearchBounds bounds = intersection.orElseThrow();

        for (int attempt = 0; attempt < config.horizontalAttempts(); attempt++) {
            int x = randomCoordinate(bounds.minimumX(), bounds.widthX());
            int z = randomCoordinate(bounds.minimumZ(), bounds.widthZ());
            int heightmapY =
                    world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
            Optional<BlockPos> safe = findSurfaceSpawn(
                    world,
                    x,
                    heightmapY,
                    z,
                    reservations,
                    config
            );
            if (safe.isPresent()) {
                return Optional.of(new SafeSpawnDestination(
                        world,
                        safe.orElseThrow(),
                        player.getYaw(),
                        0.0F
                ));
            }
        }
        return Optional.empty();
    }

    private Optional<BlockPos> findSurfaceSpawn(
            ServerWorld world,
            int x,
            int surfaceFeetY,
            int z,
            Set<ReservedSpawnLocation> reservations,
            SpawnSearchConfig config
    ) {
        // getTopYは地表の最上段ブロックの1つ上、つまりバニラの地表スポーンに
        // 必要な足元Yを返す。地下方向まで探索すると、洞窟の空洞を「安全」と誤認して
        // 地中へ再配置してしまうため、地表候補だけを採用する。
        BlockPos surface = new BlockPos(x, surfaceFeetY, z);
        if (isSafe(world, surface, reservations, config)) {
            return Optional.of(surface);
        }
        return Optional.empty();
    }

    private boolean isSafe(
            ServerWorld world,
            BlockPos feet,
            Set<ReservedSpawnLocation> reservations,
            SpawnSearchConfig config
    ) {
        if (feet.getY() <= world.getBottomY()
                || feet.getY() >= world.getTopYInclusive()) {
            return false;
        }
        Vec3d center = Vec3d.ofBottomCenter(feet);
        if (!world.getWorldBorder().contains(center)) {
            return false;
        }
        if (!farEnoughFromReservations(
                world.getRegistryKey(), feet, reservations, config)) {
            return false;
        }

        BlockPos floor = feet.down();
        BlockPos head = feet.up();
        BlockState floorState = world.getBlockState(floor);
        BlockState feetState = world.getBlockState(feet);
        BlockState headState = world.getBlockState(head);
        if (isDangerous(floorState) || isDangerous(feetState) || isDangerous(headState)) {
            return false;
        }
        if (!floorState.getFluidState().isEmpty()
                || !feetState.getFluidState().isEmpty()
                || !headState.getFluidState().isEmpty()) {
            return false;
        }
        if (!floorState.isSolidBlock(world, floor)) {
            return false;
        }
        // 足と頭の両ブロックで衝突形状が空であることを個別に確認します。
        return feetState.getCollisionShape(world, feet).isEmpty()
                && headState.getCollisionShape(world, head).isEmpty();
    }

    private boolean farEnoughFromReservations(
            RegistryKey<World> worldKey,
            BlockPos candidate,
            Set<ReservedSpawnLocation> reservations,
            SpawnSearchConfig config
    ) {
        double minimumSquared = config.minimumReservationDistance()
                * config.minimumReservationDistance();
        for (ReservedSpawnLocation reservation : reservations) {
            if (!reservation.worldKey().equals(worldKey)) {
                continue;
            }
            BlockPos reserved = reservation.blockPos();
            long deltaX = (long) candidate.getX() - reserved.getX();
            long deltaZ = (long) candidate.getZ() - reserved.getZ();
            double distanceSquared = (double) deltaX * deltaX + (double) deltaZ * deltaZ;
            // 距離0は、設定された最小距離が0でも常に重複として拒否します。
            if (distanceSquared == 0.0D || distanceSquared < minimumSquared) {
                return false;
            }
        }
        return true;
    }

    private static boolean isDangerous(BlockState state) {
        // Blocksをstaticフィールドで初期化すると、Minecraft未起動の単体テストでも
        // レジストリ初期化が走るため、実際に安全性を判定する時点で遅延参照します。
        return state.isOf(Blocks.LAVA)
                || state.isOf(Blocks.FIRE)
                || state.isOf(Blocks.SOUL_FIRE)
                || state.isOf(Blocks.CACTUS)
                || state.isOf(Blocks.MAGMA_BLOCK)
                || state.isOf(Blocks.CAMPFIRE)
                || state.isOf(Blocks.SOUL_CAMPFIRE)
                || state.isOf(Blocks.SWEET_BERRY_BUSH)
                || state.isOf(Blocks.POWDER_SNOW)
                || state.isOf(Blocks.WITHER_ROSE)
                || state.isOf(Blocks.NETHER_PORTAL)
                || state.isOf(Blocks.END_PORTAL)
                || state.isOf(Blocks.END_GATEWAY)
                || state.getFluidState().isIn(FluidTags.LAVA);
    }

    // package-private: 注入乱数による候補列をワールド生成なしで決定的に検証します。
    int randomCoordinate(int minimum, int width) {
        return Math.addExact(minimum, random.nextInt(width));
    }
}
