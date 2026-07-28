package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group;

import io.github.tontonsuifu.minecraftsuifuevent.core.participant.Participant;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.ParticipantId;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.random.RandomGenerator;

/**
 * 2〜20人を2人組と3人組へランダム編成する。
 *
 * <p>乱数生成器を外から受け取ることで、同じ参加順とseedから同じ編成を再現できる。
 * 本番の乱数源とテスト用seedを同じロジックへ安全に差し替えるためである。</p>
 */
public final class GroupAllocator {
    /** 1人組を作らずに開始できる最小参加人数。 */
    public static final int MIN_PARTICIPANTS = 2;
    public static final int MAX_PARTICIPANTS = 20;

    /**
     * 参加者をシャッフルし、3人組を最大化して編成する。
     *
     * <p>人数を3で割った余りが1の場合だけ、最後の「3+1」を「2+2」へ変換する。
     * これにより3人組を可能な限り多く保ちながら、1人組を必ず排除できる。</p>
     *
     * @param participants 登録済み参加者
     * @param random 再現可能な乱数生成器
     * @return 変更不能なグループ一覧
     */
    public List<PlayerGroup> allocate(List<Participant> participants, RandomGenerator random) {
        Objects.requireNonNull(participants, "participants");
        Objects.requireNonNull(random, "random");

        List<Participant> shuffled = new ArrayList<>(participants);
        validateParticipants(shuffled);
        shuffle(shuffled, random);

        List<Integer> groupSizes = calculateGroupSizes(shuffled.size());
        List<PlayerGroup> groups = new ArrayList<>(groupSizes.size());
        int offset = 0;
        for (int groupIndex = 0; groupIndex < groupSizes.size(); groupIndex++) {
            int groupSize = groupSizes.get(groupIndex);
            List<Participant> members = shuffled.subList(offset, offset + groupSize);
            /*
             * 下位64bitへ編成内の連番を入れ、極端なテスト用乱数が同じ値だけを
             * 返す場合でも同一ラウンド内のグループID重複を起こさない。
             */
            GroupId groupId = new GroupId(new UUID(random.nextLong(), groupIndex));
            groups.add(new PlayerGroup(groupId, members));
            offset += groupSize;
        }
        return List.copyOf(groups);
    }

    private static void validateParticipants(List<Participant> participants) {
        if (participants.size() < MIN_PARTICIPANTS || participants.size() > MAX_PARTICIPANTS) {
            throw new IllegalArgumentException(
                    "参加人数は%d〜%d人である必要があります: %d"
                            .formatted(MIN_PARTICIPANTS, MAX_PARTICIPANTS, participants.size()));
        }

        Set<ParticipantId> participantIds = new HashSet<>();
        for (Participant participant : participants) {
            Objects.requireNonNull(participant, "participantsにnullは指定できません");
            if (!participantIds.add(participant.id())) {
                throw new IllegalArgumentException("参加者UUIDが重複しています: " + participant.id().value());
            }
        }
    }

    private static List<Integer> calculateGroupSizes(int participantCount) {
        List<Integer> sizes = new ArrayList<>();
        int threePersonGroups = participantCount / 3;
        int twoPersonGroups = 0;

        if (participantCount % 3 == 1) {
            // 3+1を2+2へ置き換えるため、3人組を1つ減らす。
            threePersonGroups--;
            twoPersonGroups = 2;
        } else if (participantCount % 3 == 2) {
            twoPersonGroups = 1;
        }

        for (int i = 0; i < threePersonGroups; i++) {
            sizes.add(3);
        }
        for (int i = 0; i < twoPersonGroups; i++) {
            sizes.add(2);
        }
        return sizes;
    }

    private static void shuffle(List<Participant> participants, RandomGenerator random) {
        // Collections.shuffleはRandomを要求するため、RandomGeneratorを注入できる形で実装する。
        for (int index = participants.size() - 1; index > 0; index--) {
            int swapIndex = random.nextInt(index + 1);
            Participant current = participants.get(index);
            participants.set(index, participants.get(swapIndex));
            participants.set(swapIndex, current);
        }
    }
}
