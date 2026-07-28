package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.completion;

import io.github.tontonsuifu.minecraftsuifuevent.core.participant.Participant;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.ParticipantId;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupId;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.PlayerGroup;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.recovery.EscapeRankingEntry;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * GAME-001の合流、脱出順位、ラウンド終了を管理する正本。
 *
 * <p>ラウンドをリセットするとラウンドIDも必ず交換するため、前ラウンドで準備された
 * 遅延操作を誤って新しいグループ構成へ適用しません。</p>
 */
public final class ReunionRoundCompletion {
    public static final double REUNION_RADIUS = 5.0D;

    private RoundId roundId;
    private GroupRegistry groups;
    private final List<EscapeRankingEntry> ranking = new ArrayList<>();
    private final Set<GroupId> escapedGroups = new LinkedHashSet<>();
    private final Set<ParticipantId> escapedMembers = new LinkedHashSet<>();
    private long latestTick = -1;
    private RoundConclusion conclusion;

    public ReunionRoundCompletion(RoundId roundId, GroupRegistry groups) {
        this.roundId = Objects.requireNonNull(roundId, "roundId");
        this.groups = requireNonEmpty(groups);
    }

    /**
     * 現行チェックポイントが保持する順位一覧だけから進行中ラウンドを復元する。
     *
     * <p>最後の脱出tickを最新tickとして扱う。順位が空なら未観測状態の-1になる。</p>
     */
    public static ReunionRoundCompletion restore(
            RoundId roundId,
            GroupRegistry groups,
            List<EscapeRankingEntry> rankingEntries
    ) {
        Objects.requireNonNull(rankingEntries, "rankingEntries");
        long latestTick = rankingEntries.isEmpty()
                ? -1
                : Objects.requireNonNull(
                        rankingEntries.getLast(),
                        "rankingEntriesの要素"
                ).escapedAtTick();
        return restore(roundId, groups, rankingEntries, latestTick, Optional.empty());
    }

    /**
     * チェックポイントの順位から、再起動前の脱出済み状態を再構築する。
     *
     * <p>順位は既存の{@link EscapeRankingEntry}を直接受け取るため、チェックポイント側で
     * 変換用の別DTOを用意する必要がない。既知グループ、重複、tick順、競技順位をすべて
     * 再検証し、不整合なチェックポイントを正本へ取り込まない。</p>
     *
     * @param roundId 復元するラウンドID
     * @param groups 復元するグループ構成
     * @param rankingEntries 保存済み順位
     * @param latestTick 保存時点で最後に観測したtick。未観測なら-1
     * @param savedConclusion 保存済み終了情報
     * @return 復元済み正本
     */
    public static ReunionRoundCompletion restore(
            RoundId roundId,
            GroupRegistry groups,
            List<EscapeRankingEntry> rankingEntries,
            long latestTick,
            Optional<RoundConclusion> savedConclusion
    ) {
        ReunionRoundCompletion restored = new ReunionRoundCompletion(roundId, groups);
        Objects.requireNonNull(rankingEntries, "rankingEntries");
        Objects.requireNonNull(savedConclusion, "savedConclusion");
        if (latestTick < -1) {
            throw new IllegalArgumentException("latestTickは-1以上である必要があります");
        }

        long previousTick = -1;
        int previousRank = 0;
        for (int index = 0; index < rankingEntries.size(); index++) {
            EscapeRankingEntry entry = Objects.requireNonNull(
                    rankingEntries.get(index),
                    "rankingEntriesの要素"
            );
            PlayerGroup group = restored.groups.findGroup(entry.groupId())
                    .orElseThrow(() -> new IllegalArgumentException(
                            "rankingEntriesに未知のgroupが含まれています"
                    ));
            if (!restored.escapedGroups.add(entry.groupId())) {
                throw new IllegalArgumentException(
                        "rankingEntriesに同じgroupが重複しています"
                );
            }
            if (entry.escapedAtTick() < previousTick) {
                throw new IllegalArgumentException(
                        "rankingEntriesのtickが逆行しています"
                );
            }
            int expectedRank = index == 0
                    ? 1
                    : entry.escapedAtTick() == previousTick
                            ? previousRank
                            : index + 1;
            if (entry.rank() != expectedRank) {
                throw new IllegalArgumentException(
                        "rankingEntriesが競技順位になっていません"
                );
            }
            restored.ranking.add(entry);
            group.members().forEach(member -> restored.escapedMembers.add(member.id()));
            previousTick = entry.escapedAtTick();
            previousRank = entry.rank();
        }
        if (!rankingEntries.isEmpty() && latestTick < previousTick) {
            throw new IllegalArgumentException(
                    "latestTickは最後の脱出tickより前にできません"
            );
        }
        restored.latestTick = latestTick;

        boolean allEscaped =
                restored.escapedGroups.size() == restored.groups.groups().size();
        RoundConclusion conclusion = savedConclusion.orElse(null);
        if (allEscaped) {
            if (conclusion == null) {
                conclusion = new RoundConclusion(
                        RoundEndReason.ALL_GROUPS_ESCAPED,
                        previousTick
                );
            } else if (conclusion.reason() != RoundEndReason.ALL_GROUPS_ESCAPED) {
                throw new IllegalArgumentException(
                        "全グループ脱出済みの終了理由はALL_GROUPS_ESCAPEDである必要があります"
                );
            } else if (conclusion.finishedAtTick() != previousTick) {
                throw new IllegalArgumentException(
                        "ALL_GROUPS_ESCAPEDの終了tickは最後の脱出tickと一致する必要があります"
                );
            }
        } else if (conclusion != null
                && conclusion.reason() == RoundEndReason.ALL_GROUPS_ESCAPED) {
            throw new IllegalArgumentException(
                    "未脱出グループがある状態でALL_GROUPS_ESCAPEDにはできません"
            );
        }
        if (conclusion != null && conclusion.finishedAtTick() > latestTick) {
            throw new IllegalArgumentException(
                    "latestTickは終了tickより前にできません"
            );
        }
        if (conclusion != null && conclusion.finishedAtTick() < previousTick) {
            throw new IllegalArgumentException(
                    "終了tickは最後の脱出tickより前にできません"
            );
        }
        restored.conclusion = conclusion;
        return restored;
    }

    /**
     * コマンド実行者から半径5.0以内へ同じグループの全員が集まっているかを判定する。
     */
    public synchronized EscapeAttemptResult attemptEscape(EscapeAttempt attempt) {
        Objects.requireNonNull(attempt, "attempt");
        if (!roundId.equals(attempt.roundId())) {
            return EscapeAttemptResult.rejected(EscapeAttemptStatus.ROUND_MISMATCH);
        }
        Optional<PlayerGroup> foundGroup = groups.findGroup(attempt.groupId());
        if (foundGroup.isEmpty()) {
            return observe(attempt.tick(), EscapeAttemptStatus.UNKNOWN_GROUP);
        }
        PlayerGroup group = foundGroup.get();
        if (!group.contains(attempt.executorId())) {
            return observe(attempt.tick(), EscapeAttemptStatus.EXECUTOR_NOT_IN_GROUP);
        }
        if (attempt.tick() < latestTick) {
            return EscapeAttemptResult.rejected(EscapeAttemptStatus.TICK_REGRESSION);
        }
        latestTick = attempt.tick();
        if (escapedGroups.contains(group.id())) {
            return EscapeAttemptResult.rejected(EscapeAttemptStatus.ALREADY_ESCAPED);
        }
        if (conclusion != null) {
            return EscapeAttemptResult.rejected(EscapeAttemptStatus.ROUND_FINISHED);
        }

        Set<ParticipantId> memberIds = group.members().stream()
                .map(Participant::id)
                .collect(Collectors.toUnmodifiableSet());
        if (attempt.positions().keySet().stream().anyMatch(id -> !memberIds.contains(id))) {
            return EscapeAttemptResult.rejected(EscapeAttemptStatus.OTHER_GROUP_MEMBER);
        }
        if (!attempt.positions().keySet().containsAll(memberIds)) {
            return EscapeAttemptResult.rejected(EscapeAttemptStatus.MISSING_MEMBER);
        }

        WorldPosition center = attempt.positions().get(attempt.executorId());
        if (center == null) {
            return EscapeAttemptResult.rejected(EscapeAttemptStatus.MISSING_MEMBER);
        }
        for (Participant member : group.members()) {
            WorldPosition memberPosition = attempt.positions().get(member.id());
            if (!center.dimension().equals(memberPosition.dimension())) {
                return EscapeAttemptResult.rejected(EscapeAttemptStatus.DIMENSION_MISMATCH);
            }
            if (!center.isWithin(memberPosition, REUNION_RADIUS)) {
                return EscapeAttemptResult.rejected(EscapeAttemptStatus.OUT_OF_RANGE);
            }
        }

        int rank = ranking.isEmpty() || ranking.getLast().escapedAtTick() != attempt.tick()
                ? ranking.size() + 1
                : ranking.getLast().rank();
        EscapeRankingEntry entry = new EscapeRankingEntry(group.id(), rank, attempt.tick());
        ranking.add(entry);
        escapedGroups.add(group.id());
        group.members().forEach(member -> escapedMembers.add(member.id()));
        if (escapedGroups.size() == groups.groups().size()) {
            conclusion = new RoundConclusion(RoundEndReason.ALL_GROUPS_ESCAPED, attempt.tick());
        }
        return EscapeAttemptResult.escaped(entry);
    }

    /**
     * 制限時間切れとしてラウンドを終了する。
     */
    public synchronized TimeLimitResult finishByTimeLimit(long tick) {
        if (tick < 0) {
            throw new IllegalArgumentException("tickは0以上である必要があります");
        }
        if (tick < latestTick) {
            return TimeLimitResult.TICK_REGRESSION;
        }
        latestTick = tick;
        if (conclusion != null) {
            return TimeLimitResult.ALREADY_FINISHED;
        }
        conclusion = new RoundConclusion(RoundEndReason.TIME_LIMIT, tick);
        return TimeLimitResult.FINISHED;
    }

    /**
     * 別グループ構成の次ラウンドへ完全に初期化する。
     *
     * <p>ラウンドIDの再利用は禁止し、順位、脱出者、終了理由、観測tickをすべて破棄する。</p>
     */
    public synchronized void reset(RoundId nextRoundId, GroupRegistry nextGroups) {
        Objects.requireNonNull(nextRoundId, "nextRoundId");
        if (roundId.equals(nextRoundId)) {
            throw new IllegalArgumentException("次ラウンドには新しいroundIdが必要です");
        }
        roundId = nextRoundId;
        groups = requireNonEmpty(nextGroups);
        ranking.clear();
        escapedGroups.clear();
        escapedMembers.clear();
        latestTick = -1;
        conclusion = null;
    }

    public synchronized RoundId roundId() {
        return roundId;
    }

    public synchronized List<EscapeRankingEntry> rankingEntries() {
        return List.copyOf(ranking);
    }

    public synchronized Set<GroupId> escapedGroupIds() {
        return Set.copyOf(escapedGroups);
    }

    public synchronized Set<ParticipantId> escapedMemberIds() {
        return Set.copyOf(escapedMembers);
    }

    public synchronized boolean allGroupsEscaped() {
        return escapedGroups.size() == groups.groups().size();
    }

    public synchronized Optional<RoundConclusion> conclusion() {
        return Optional.ofNullable(conclusion);
    }

    public synchronized long latestTick() {
        return latestTick;
    }

    private EscapeAttemptResult observe(long tick, EscapeAttemptStatus status) {
        if (tick < latestTick) {
            return EscapeAttemptResult.rejected(EscapeAttemptStatus.TICK_REGRESSION);
        }
        latestTick = tick;
        return EscapeAttemptResult.rejected(status);
    }

    private static GroupRegistry requireNonEmpty(GroupRegistry groups) {
        Objects.requireNonNull(groups, "groups");
        if (groups.groups().isEmpty()) {
            throw new IllegalArgumentException("groupsは空にできません");
        }
        return groups;
    }
}
