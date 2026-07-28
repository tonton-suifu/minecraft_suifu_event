package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.completion;

import io.github.tontonsuifu.minecraftsuifuevent.core.participant.Participant;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.ParticipantId;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupId;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.PlayerGroup;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.recovery.EscapeRankingEntry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReunionRoundCompletionTest {
    private Participant alice;
    private Participant bob;
    private Participant carol;
    private Participant dave;
    private Participant eve;
    private Participant frank;
    private GroupId firstGroupId;
    private GroupId secondGroupId;
    private GroupId thirdGroupId;
    private GroupRegistry groups;
    private RoundId roundId;
    private ReunionRoundCompletion completion;

    @BeforeEach
    void prepare() {
        alice = participant("alice");
        bob = participant("bob");
        carol = participant("carol");
        dave = participant("dave");
        eve = participant("eve");
        frank = participant("frank");
        firstGroupId = groupId();
        secondGroupId = groupId();
        thirdGroupId = groupId();
        groups = new GroupRegistry(List.of(
                new PlayerGroup(firstGroupId, List.of(alice, bob)),
                new PlayerGroup(secondGroupId, List.of(carol, dave)),
                new PlayerGroup(thirdGroupId, List.of(eve, frank))
        ));
        roundId = RoundId.create();
        completion = new ReunionRoundCompletion(roundId, groups);
    }

    @Test
    void 実行者を中心に同一dimensionの半径5境界なら脱出する() {
        EscapeAttemptResult result = completion.attemptEscape(attempt(
                firstGroupId,
                alice,
                10,
                Map.of(
                        alice.id(), position("overworld", 0, 64, 0),
                        bob.id(), position("overworld", 3, 68, 0)
                )
        ));

        assertEquals(EscapeAttemptStatus.ESCAPED, result.status());
        assertEquals(1, result.rankingEntry().orElseThrow().rank());
        assertEquals(List.of(result.rankingEntry().orElseThrow()), completion.rankingEntries());
        assertEquals(java.util.Set.of(firstGroupId), completion.escapedGroupIds());
        assertEquals(java.util.Set.of(alice.id(), bob.id()), completion.escapedMemberIds());
        assertFalse(completion.allGroupsEscaped());
    }

    @Test
    void 直線距離が5を超える場合は拒否する() {
        EscapeAttemptResult result = completion.attemptEscape(attempt(
                firstGroupId,
                alice,
                1,
                Map.of(alice.id(), position("overworld", 0, 0, 0),
                        bob.id(), position("overworld", 5.000_001, 0, 0))
        ));

        assertEquals(EscapeAttemptStatus.OUT_OF_RANGE, result.status());
        assertTrue(completion.rankingEntries().isEmpty());
    }

    @Test
    void dimension不一致を距離より先に明示する() {
        EscapeAttemptResult result = completion.attemptEscape(attempt(
                firstGroupId,
                alice,
                1,
                Map.of(alice.id(), position("overworld", 0, 0, 0),
                        bob.id(), position("the_nether", 0, 0, 0))
        ));

        assertEquals(EscapeAttemptStatus.DIMENSION_MISMATCH, result.status());
    }

    @Test
    void 不足メンバーと他グループ混入を明示する() {
        assertEquals(EscapeAttemptStatus.MISSING_MEMBER, completion.attemptEscape(attempt(
                firstGroupId, alice, 1, Map.of(alice.id(), position("overworld", 0, 0, 0))
        )).status());

        assertEquals(EscapeAttemptStatus.OTHER_GROUP_MEMBER, completion.attemptEscape(attempt(
                firstGroupId,
                alice,
                2,
                Map.of(
                        alice.id(), position("overworld", 0, 0, 0),
                        bob.id(), position("overworld", 0, 0, 0),
                        carol.id(), position("overworld", 0, 0, 0)
                )
        )).status());
    }

    @Test
    void 未知groupと別groupの実行者を明示する() {
        assertEquals(EscapeAttemptStatus.UNKNOWN_GROUP, completion.attemptEscape(attempt(
                groupId(), alice, 1, Map.of()
        )).status());
        assertEquals(EscapeAttemptStatus.EXECUTOR_NOT_IN_GROUP, completion.attemptEscape(attempt(
                firstGroupId, carol, 2, Map.of()
        )).status());
    }

    @Test
    void 同じグループは一度だけ脱出できる() {
        assertEquals(EscapeAttemptStatus.ESCAPED, completion.attemptEscape(closeAttempt(
                firstGroupId, alice, bob, 1
        )).status());
        assertEquals(EscapeAttemptStatus.ALREADY_ESCAPED, completion.attemptEscape(closeAttempt(
                firstGroupId, alice, bob, 2
        )).status());
        assertEquals(1, completion.rankingEntries().size());
    }

    @Test
    void 同一tickを同順位にして次順位は競技順位になる() {
        completion.attemptEscape(closeAttempt(firstGroupId, alice, bob, 20));
        completion.attemptEscape(closeAttempt(secondGroupId, carol, dave, 20));
        completion.attemptEscape(closeAttempt(thirdGroupId, eve, frank, 21));

        assertEquals(List.of(1, 1, 3), completion.rankingEntries().stream()
                .map(entry -> entry.rank())
                .toList());
        assertEquals(
                RoundEndReason.ALL_GROUPS_ESCAPED,
                completion.conclusion().orElseThrow().reason()
        );
        assertEquals(21, completion.conclusion().orElseThrow().finishedAtTick());
        assertTrue(completion.allGroupsEscaped());
    }

    @Test
    void tick逆行を拒否して状態を変更しない() {
        completion.attemptEscape(closeAttempt(firstGroupId, alice, bob, 10));

        EscapeAttemptResult result = completion.attemptEscape(closeAttempt(
                secondGroupId, carol, dave, 9
        ));

        assertEquals(EscapeAttemptStatus.TICK_REGRESSION, result.status());
        assertEquals(1, completion.rankingEntries().size());
        assertEquals(10, completion.latestTick());
    }

    @Test
    void 時間切れを終了理由として保持し以後の脱出を拒否する() {
        assertEquals(TimeLimitResult.FINISHED, completion.finishByTimeLimit(100));
        assertEquals(RoundEndReason.TIME_LIMIT, completion.conclusion().orElseThrow().reason());
        assertEquals(EscapeAttemptStatus.ROUND_FINISHED, completion.attemptEscape(closeAttempt(
                firstGroupId, alice, bob, 100
        )).status());
        assertEquals(TimeLimitResult.ALREADY_FINISHED, completion.finishByTimeLimit(101));
    }

    @Test
    void 時間切れでもtick逆行を拒否する() {
        completion.attemptEscape(attempt(
                firstGroupId, alice, 50, Map.of(alice.id(), position("overworld", 0, 0, 0))
        ));

        assertEquals(TimeLimitResult.TICK_REGRESSION, completion.finishByTimeLimit(49));
        assertTrue(completion.conclusion().isEmpty());
    }

    @Test
    void resetで別registryへ交換し全ラウンド状態を破棄する() {
        completion.attemptEscape(closeAttempt(firstGroupId, alice, bob, 10));
        RoundId previousRoundId = roundId;
        RoundId nextRoundId = RoundId.create();
        GroupId nextGroupId = groupId();
        Participant grace = participant("grace");
        Participant heidi = participant("heidi");
        GroupRegistry nextGroups = new GroupRegistry(List.of(
                new PlayerGroup(nextGroupId, List.of(grace, heidi))
        ));

        completion.reset(nextRoundId, nextGroups);

        assertEquals(nextRoundId, completion.roundId());
        assertEquals(-1, completion.latestTick());
        assertTrue(completion.rankingEntries().isEmpty());
        assertTrue(completion.escapedGroupIds().isEmpty());
        assertTrue(completion.escapedMemberIds().isEmpty());
        assertTrue(completion.conclusion().isEmpty());
        assertEquals(EscapeAttemptStatus.ROUND_MISMATCH, completion.attemptEscape(
                new EscapeAttempt(
                        previousRoundId,
                        firstGroupId,
                        alice.id(),
                        closePositions(alice, bob),
                        11
                )
        ).status());
        assertEquals(EscapeAttemptStatus.ESCAPED, completion.attemptEscape(
                new EscapeAttempt(
                        nextRoundId,
                        nextGroupId,
                        grace.id(),
                        closePositions(grace, heidi),
                        0
                )
        ).status());
    }

    @Test
    void resetで同じroundIdの再利用を拒否する() {
        assertThrows(IllegalArgumentException.class, () -> completion.reset(roundId, groups));
    }

    @Test
    void 位置入力と公開コレクションは外部から変更できない() {
        Map<ParticipantId, WorldPosition> mutable = new LinkedHashMap<>(closePositions(alice, bob));
        EscapeAttempt attempt = new EscapeAttempt(roundId, firstGroupId, alice.id(), mutable, 1);
        mutable.clear();
        assertEquals(EscapeAttemptStatus.ESCAPED, completion.attemptEscape(attempt).status());

        assertThrows(UnsupportedOperationException.class, () ->
                completion.rankingEntries().clear());
        assertThrows(UnsupportedOperationException.class, () ->
                completion.escapedGroupIds().clear());
        assertThrows(UnsupportedOperationException.class, () ->
                completion.escapedMemberIds().clear());
    }

    @Test
    void 非有限座標と負tickを拒否する() {
        assertThrows(IllegalArgumentException.class, () ->
                position("overworld", Double.NaN, 0, 0));
        assertThrows(IllegalArgumentException.class, () ->
                new EscapeAttempt(roundId, firstGroupId, alice.id(), Map.of(), -1));
    }

    @Test
    void checkpointの途中順位から脱出済みgroupとmemberを復元する() {
        ReunionRoundCompletion restored = ReunionRoundCompletion.restore(
                roundId,
                groups,
                List.of(new EscapeRankingEntry(
                        firstGroupId,
                        1,
                        20
                )),
                25,
                Optional.empty()
        );

        assertEquals(java.util.Set.of(firstGroupId), restored.escapedGroupIds());
        assertEquals(java.util.Set.of(alice.id(), bob.id()), restored.escapedMemberIds());
        assertEquals(25, restored.latestTick());
        assertTrue(restored.conclusion().isEmpty());
        assertEquals(EscapeAttemptStatus.ALREADY_ESCAPED, restored.attemptEscape(
                new EscapeAttempt(
                        roundId,
                        firstGroupId,
                        alice.id(),
                        closePositions(alice, bob),
                        26
                )
        ).status());
        assertEquals(EscapeAttemptStatus.ESCAPED, restored.attemptEscape(
                new EscapeAttempt(
                        roundId,
                        secondGroupId,
                        carol.id(),
                        closePositions(carol, dave),
                        26
                )
        ).status());
        assertEquals(2, restored.rankingEntries().getLast().rank());
    }

    @Test
    void checkpointの全group脱出から終了を推論する() {
        ReunionRoundCompletion restored = ReunionRoundCompletion.restore(
                roundId,
                groups,
                List.of(
                        new EscapeRankingEntry(
                                firstGroupId, 1, 20),
                        new EscapeRankingEntry(
                                secondGroupId, 1, 20),
                        new EscapeRankingEntry(
                                thirdGroupId, 3, 21)
                ),
                21,
                Optional.empty()
        );

        assertEquals(
                RoundEndReason.ALL_GROUPS_ESCAPED,
                restored.conclusion().orElseThrow().reason()
        );
    }

    @Test
    void 現行checkpoint向け簡易restoreは最終脱出tickを採用する() {
        ReunionRoundCompletion restored = ReunionRoundCompletion.restore(
                roundId,
                groups,
                List.of(new EscapeRankingEntry(firstGroupId, 1, 20))
        );

        assertEquals(20, restored.latestTick());
        assertEquals(java.util.Set.of(firstGroupId), restored.escapedGroupIds());
    }

    @Test
    void 不整合なcheckpoint順位を拒否する() {
        assertThrows(IllegalArgumentException.class, () ->
                ReunionRoundCompletion.restore(
                        roundId,
                        groups,
                        List.of(
                                new EscapeRankingEntry(
                                        firstGroupId, 1, 20),
                                new EscapeRankingEntry(
                                        firstGroupId, 2, 21)
                        ),
                        21,
                        Optional.empty()
                ));
        assertThrows(IllegalArgumentException.class, () ->
                ReunionRoundCompletion.restore(
                        roundId,
                        groups,
                        List.of(new EscapeRankingEntry(
                                secondGroupId, 2, 20)),
                        20,
                        Optional.empty()
                ));
        assertThrows(IllegalArgumentException.class, () ->
                ReunionRoundCompletion.restore(
                        roundId,
                        groups,
                        List.of(new EscapeRankingEntry(
                                firstGroupId, 1, 20)),
                        19,
                        Optional.empty()
                ));
        assertThrows(IllegalArgumentException.class, () ->
                ReunionRoundCompletion.restore(
                        roundId,
                        groups,
                        List.of(new EscapeRankingEntry(
                                firstGroupId, 1, 20)),
                        30,
                        Optional.of(new RoundConclusion(RoundEndReason.TIME_LIMIT, 19))
                ));
    }

    private EscapeAttempt closeAttempt(
            GroupId groupId,
            Participant executor,
            Participant other,
            long tick
    ) {
        return attempt(groupId, executor, tick, closePositions(executor, other));
    }

    private EscapeAttempt attempt(
            GroupId groupId,
            Participant executor,
            long tick,
            Map<ParticipantId, WorldPosition> positions
    ) {
        return new EscapeAttempt(roundId, groupId, executor.id(), positions, tick);
    }

    private Map<ParticipantId, WorldPosition> closePositions(
            Participant executor,
            Participant other
    ) {
        return Map.of(
                executor.id(), position("overworld", 0, 64, 0),
                other.id(), position("overworld", 1, 64, 1)
        );
    }

    private static WorldPosition position(
            String dimension,
            double x,
            double y,
            double z
    ) {
        return new WorldPosition(dimension, x, y, z);
    }

    private static Participant participant(String name) {
        return new Participant(ParticipantId.of(UUID.randomUUID()), name);
    }

    private static GroupId groupId() {
        return new GroupId(UUID.randomUUID());
    }
}
