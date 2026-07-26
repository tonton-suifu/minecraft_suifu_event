package io.github.tontonsuifu.minecraftsuifuevent.core.participant;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * UUIDを正本として試合参加登録を管理する。
 *
 * <p>表示名は検索キーに使わない。名前変更や同名プレイヤーがいても
 * 同一人物の判定が揺れないようにするためである。</p>
 */
public final class ParticipantRegistry {
    private final Map<ParticipantId, Participant> participants = new LinkedHashMap<>();

    /**
     * 参加者を登録する。
     *
     * @param participant 登録する参加者
     * @throws IllegalStateException 同じUUIDが登録済みの場合
     */
    public synchronized void register(Participant participant) {
        Objects.requireNonNull(participant, "participant");
        if (participants.putIfAbsent(participant.id(), participant) != null) {
            throw new IllegalStateException("参加者は登録済みです: " + participant.id().value());
        }
    }

    /**
     * 参加登録を解除する。
     *
     * @param id 参加者ID
     * @return 登録されていた参加者
     */
    public synchronized Optional<Participant> unregister(ParticipantId id) {
        Objects.requireNonNull(id, "id");
        return Optional.ofNullable(participants.remove(id));
    }

    /**
     * UUIDベースで参加者を検索する。
     *
     * @param id 参加者ID
     * @return 見つかった参加者
     */
    public synchronized Optional<Participant> find(ParticipantId id) {
        Objects.requireNonNull(id, "id");
        return Optional.ofNullable(participants.get(id));
    }

    /**
     * 登録順を保持した変更不能スナップショットを返す。
     *
     * <p>内部コレクションを公開すると、参加コマンドを経由せず登録状態を変更でき、
     * UUID重複検査や監査の前提が崩れるためコピーを返す。</p>
     *
     * @return 参加者一覧
     */
    public synchronized List<Participant> participants() {
        return List.copyOf(new ArrayList<>(participants.values()));
    }

    /**
     * 登録人数を返す。
     *
     * @return 登録人数
     */
    public synchronized int size() {
        return participants.size();
    }

    /**
     * 全参加登録を解除する。
     */
    public synchronized void clear() {
        participants.clear();
    }
}
