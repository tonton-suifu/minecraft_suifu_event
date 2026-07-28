package io.github.tontonsuifu.minecraftsuifuevent.fabric.completion;

import io.github.tontonsuifu.minecraftsuifuevent.core.game.GameSessionId;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.Participant;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.ParticipantId;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.game.SharedSurvivalRuntimeContext;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.completion.EscapeAttempt;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.completion.EscapeAttemptResult;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.completion.ReunionRoundCompletion;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.completion.RoundEndReason;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.completion.RoundId;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.completion.TimeLimitResult;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.completion.WorldPosition;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.PlayerGroup;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.world.GameMode;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * GAME-001の純Java完了判定をMinecraftプレイヤーへ接続します。
 *
 * <p>座標取得とゲームモード変更だけをこのクラスへ閉じ込め、順位・距離・終了理由の判定は
 * {@link ReunionRoundCompletion}へ委譲します。</p>
 */
public final class ReunionCompletionCoordinator {
    private final ActiveSharedSurvivalContextProvider contextProvider;
    private final RoundFinishHandler finishHandler;

    private GameSessionId loadedSessionId;
    private ReunionRoundCompletion completion;
    private RoundId nextRoundOverride;
    private final FinishNotificationGate finishGate = new FinishNotificationGate();
    private boolean timeLimitFinished;
    private long tickOffset;

    public ReunionCompletionCoordinator(
            ActiveSharedSurvivalContextProvider contextProvider,
            RoundFinishHandler finishHandler
    ) {
        this.contextProvider = Objects.requireNonNull(contextProvider, "contextProvider");
        this.finishHandler = Objects.requireNonNull(finishHandler, "finishHandler");
    }

    /**
     * コマンド実行者のグループについて合流・脱出を判定します。
     */
    public synchronized EscapeCommandResult escape(
            MinecraftServer server,
            ServerPlayerEntity executor
    ) {
        assertMainThread(server);
        Objects.requireNonNull(executor, "executor");
        Optional<SharedSurvivalRuntimeContext> active = contextProvider.current();
        if (active.isEmpty()) {
            return EscapeCommandResult.unavailable("現在、進行中の試合はありません。");
        }
        SharedSurvivalRuntimeContext context = active.get();
        ReunionRoundCompletion round = load(context, server);
        ParticipantId executorId = ParticipantId.of(executor.getUuid());
        Optional<PlayerGroup> foundGroup =
                context.groups().findGroupByParticipant(executorId);
        if (foundGroup.isEmpty()) {
            return EscapeCommandResult.unavailable(
                    "あなたは現在の試合グループに所属していません。"
            );
        }

        Map<ParticipantId, WorldPosition> positions = new LinkedHashMap<>();
        for (Participant member : foundGroup.get().members()) {
            ServerPlayerEntity online =
                    server.getPlayerManager().getPlayer(member.id().value());
            if (online == null) {
                // 純Java判定へ欠員のまま渡し、MISSING_MEMBERとして統一して扱います。
                continue;
            }
            positions.put(member.id(), toWorldPosition(online));
        }

        long tick = logicalTick(server);
        EscapeAttemptResult result = round.attemptEscape(new EscapeAttempt(
                round.roundId(),
                foundGroup.get().id(),
                executorId,
                positions,
                tick
        ));
        boolean newlyEscaped = result.status()
                == io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.completion.EscapeAttemptStatus.ESCAPED;
        if (newlyEscaped) {
            context.replaceEscapeRanking(round.rankingEntries());
            setGroupSpectator(server, foundGroup.get());
        }
        if (round.allGroupsEscaped()
                && !finishGate.isNotified(context.sessionId())) {
            boolean saved = finishGate.finishAllEscaped(
                    context.sessionId(),
                    tick,
                    finishHandler
            );
            if (!saved) {
                return EscapeCommandResult.unavailable(
                        "脱出状態は記録しましたが、試合終了の保存に失敗しました。"
                                + "安全に再試行できるため、もう一度 /event escape を実行してください。"
                );
            }
            if (!newlyEscaped) {
                return new EscapeCommandResult(
                        true,
                        result.status(),
                        "試合終了の保存を再試行し、正常に完了しました。"
                );
            }
        }
        return EscapeResultMessages.from(result);
    }

    /**
     * 制限時間によって試合を終了し、現在オンラインの全参加者を観戦者にします。
     */
    public synchronized TimeLimitCompletionResult finishByTimeLimit(
            MinecraftServer server,
            long tick
    ) {
        assertMainThread(server);
        Optional<SharedSurvivalRuntimeContext> active = contextProvider.current();
        if (active.isEmpty()) {
            return new TimeLimitCompletionResult(
                    false,
                    TimeLimitResult.ALREADY_FINISHED,
                    "進行中の試合がないため、制限時間終了を適用できません。"
            );
        }
        SharedSurvivalRuntimeContext context = active.get();
        ReunionRoundCompletion round = load(context, server);
        long normalizedTick = Math.max(tick, logicalTick(server));
        TimeLimitResult result = round.finishByTimeLimit(normalizedTick);
        boolean isTimeLimitConclusion = round.conclusion()
                .map(conclusion -> conclusion.reason() == RoundEndReason.TIME_LIMIT)
                .orElse(false);
        if (!isTimeLimitConclusion) {
            return new TimeLimitCompletionResult(
                    false,
                    result,
                    "別の終了理由が確定済みのため、制限時間終了は適用されませんでした。"
            );
        }
        boolean saved = finishGate.finishByTimeLimit(
                context.sessionId(),
                normalizedTick,
                finishHandler
        );
        if (saved) {
            timeLimitFinished = true;
            // 終了保存より先に観戦化すると、保存失敗時に試合へ戻れなくなるため成功後に行います。
            setAllParticipantsSpectator(server, context);
            return new TimeLimitCompletionResult(
                    true,
                    result,
                    "制限時間により試合を終了しました。"
            );
        }
        return new TimeLimitCompletionResult(
                false,
                result,
                "制限時間終了の保存に失敗しました。次のtickで安全に再試行します。"
        );
    }

    /** サーバーの現在tickを用いて制限時間終了を適用します。 */
    public synchronized TimeLimitCompletionResult finishByTimeLimit(
            MinecraftServer server
    ) {
        return finishByTimeLimit(server, logicalTick(server));
    }

    /**
     * 復旧直後に、すでに脱出済みのオンライン参加者を観戦者へ戻します。
     */
    public synchronized void restoreEscapedPlayers(MinecraftServer server) {
        assertMainThread(server);
        Optional<SharedSurvivalRuntimeContext> active = contextProvider.current();
        if (active.isEmpty()) {
            return;
        }
        SharedSurvivalRuntimeContext context = active.get();
        ReunionRoundCompletion round = load(context, server);
        if (timeLimitFinished
                || round.conclusion()
                .map(conclusion -> conclusion.reason() == RoundEndReason.TIME_LIMIT)
                .orElse(false)) {
            setAllParticipantsSpectator(server, context);
            return;
        }
        round.escapedMemberIds().forEach(id -> {
            ServerPlayerEntity player = server.getPlayerManager().getPlayer(id.value());
            if (player != null) {
                player.changeGameMode(GameMode.SPECTATOR);
            }
        });
    }

    /**
     * 再接続した1人について、保存済み脱出状態に応じて観戦者へ戻します。
     */
    public synchronized void restorePlayerOnJoin(
            MinecraftServer server,
            ServerPlayerEntity player
    ) {
        assertMainThread(server);
        Optional<SharedSurvivalRuntimeContext> active = contextProvider.current();
        if (active.isEmpty()) {
            return;
        }
        ReunionRoundCompletion round = load(active.get(), server);
        ParticipantId participantId = ParticipantId.of(player.getUuid());
        if (timeLimitFinished || round.escapedMemberIds().contains(participantId)) {
            player.changeGameMode(GameMode.SPECTATOR);
        }
    }

    /**
     * FINISHEDチェックポイントをruntimeへactivateせず、再接続した参加者を観戦へ戻します。
     *
     * <p>全組脱出でも時間切れでも、終了済み試合の参加者は全員スペクテイターです。
     * 所属していない管理者には影響しません。</p>
     */
    public synchronized void restoreFinishedPlayerOnJoin(
            MinecraftServer server,
            ServerPlayerEntity player,
            SharedSurvivalRuntimeContext finishedContext
    ) {
        assertMainThread(server);
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(finishedContext, "finishedContext");
        ParticipantId playerId = ParticipantId.of(player.getUuid());
        boolean wasParticipant = finishedContext.participants().stream()
                .anyMatch(participant -> participant.id().equals(playerId));
        if (wasParticipant) {
            player.changeGameMode(GameMode.SPECTATOR);
        }
    }

    /** チェックポイント削除成功後に、前試合の完了判定キャッシュを破棄します。 */
    public synchronized void clearForReset(MinecraftServer server) {
        assertMainThread(server);
        loadedSessionId = null;
        completion = null;
        nextRoundOverride = null;
        finishGate.reset();
        timeLimitFinished = false;
        tickOffset = 0;
    }

    /**
     * 同じサーバー起動中に次ラウンドへ交換します。
     *
     * <p>呼び出し側が新しいラウンドIDを渡すため、前ラウンドの遅延操作を混入させません。</p>
     */
    public synchronized void resetRound(
            MinecraftServer server,
            RoundId nextRoundId
    ) {
        assertMainThread(server);
        Objects.requireNonNull(nextRoundId, "nextRoundId");
        nextRoundOverride = nextRoundId;
        loadedSessionId = null;
        completion = null;
        finishGate.reset();
        timeLimitFinished = false;
        tickOffset = 0;
        contextProvider.current().ifPresent(context ->
                context.replaceEscapeRanking(java.util.List.of()));
    }

    /** セッションUUIDを安定したラウンドIDへ変換します。 */
    public static RoundId roundIdOf(GameSessionId sessionId) {
        Objects.requireNonNull(sessionId, "sessionId");
        return new RoundId(sessionId.value());
    }

    private ReunionRoundCompletion load(
            SharedSurvivalRuntimeContext context,
            MinecraftServer server
    ) {
        if (completion != null && context.sessionId().equals(loadedSessionId)) {
            return completion;
        }
        RoundId roundId = nextRoundOverride != null
                ? nextRoundOverride
                : roundIdOf(context.sessionId());
        completion = ReunionRoundCompletion.restore(
                roundId,
                context.groups(),
                context.escapeRanking()
        );
        loadedSessionId = context.sessionId();
        nextRoundOverride = null;
        finishGate.reset();
        timeLimitFinished = false;
        // 再起動でMinecraftServerのtickが0付近へ戻っても、保存順位のtickより後を生成します。
        tickOffset = Math.max(
                0L,
                completion.latestTick() + 1L - server.getTicks()
        );
        return completion;
    }

    private long logicalTick(MinecraftServer server) {
        return (long) server.getTicks() + tickOffset;
    }

    private static WorldPosition toWorldPosition(ServerPlayerEntity player) {
        return new WorldPosition(
                player.getWorld().getRegistryKey().getValue().toString(),
                player.getX(),
                player.getY(),
                player.getZ()
        );
    }

    private static void setGroupSpectator(
            MinecraftServer server,
            PlayerGroup group
    ) {
        for (Participant member : group.members()) {
            ServerPlayerEntity player =
                    server.getPlayerManager().getPlayer(member.id().value());
            if (player != null) {
                player.changeGameMode(GameMode.SPECTATOR);
            }
        }
    }

    private static void setAllParticipantsSpectator(
            MinecraftServer server,
            SharedSurvivalRuntimeContext context
    ) {
        for (Participant participant : context.participants()) {
            ServerPlayerEntity player =
                    server.getPlayerManager().getPlayer(participant.id().value());
            if (player != null) {
                player.changeGameMode(GameMode.SPECTATOR);
            }
        }
    }

    private static void assertMainThread(MinecraftServer server) {
        Objects.requireNonNull(server, "server");
        if (!server.isOnThread()) {
            throw new IllegalStateException(
                    "完了処理はサーバーのメインスレッドで実行してください。"
            );
        }
    }
}
