package io.github.tontonsuifu.minecraftsuifuevent.fabric.lobby;

import io.github.tontonsuifu.minecraftsuifuevent.core.participant.Participant;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.ParticipantId;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.lobby.LobbyState;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.lobby.SharedSurvivalLobby;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupAllocator;

import java.util.List;
import java.util.Objects;

/**
 * Fabricのコマンド型から独立したGAME-001ロビー操作。
 *
 * <p>グループ確定や配置などの実開始処理は{@link StartRequestHandler}へ委譲し、
 * ハンドラーが同じロビーを確定したことを成功条件にします。</p>
 */
public final class LobbyCommandCoordinator {
    private static final int MIN_PARTICIPANTS = GroupAllocator.MIN_PARTICIPANTS;
    private static final int MAX_PARTICIPANTS = GroupAllocator.MAX_PARTICIPANTS;

    private final SharedSurvivalLobby lobby;
    private StartRequestHandler startRequestHandler;

    public LobbyCommandCoordinator(
            SharedSurvivalLobby lobby,
            StartRequestHandler startRequestHandler
    ) {
        this.lobby = Objects.requireNonNull(lobby, "lobby");
        this.startRequestHandler =
                Objects.requireNonNull(startRequestHandler, "startRequestHandler");
    }

    /**
     * 同じロビーを維持したまま、後続の開始処理を接続する。
     *
     * <p>Fabricサーバー起動後にMinecraftServerを捕捉したアダプターを
     * 差し込む用途で使用します。</p>
     */
    public synchronized void installStartRequestHandler(
            StartRequestHandler startRequestHandler
    ) {
        this.startRequestHandler =
                Objects.requireNonNull(startRequestHandler, "startRequestHandler");
    }

    /** プレイヤーをUUID基準で参加登録する。 */
    public synchronized LobbyCommandResult join(Participant participant) {
        Objects.requireNonNull(participant, "participant");
        if (lobby.state() != LobbyState.WAITING) {
            return LobbyCommandResult.failure(
                    "開始要求後のため、ロビーへ参加できません。");
        }
        try {
            lobby.join(participant);
            return LobbyCommandResult.success(
                    participant.displayName() + " をロビーへ登録しました。参加者: "
                            + lobby.participantCount() + "人");
        } catch (IllegalArgumentException exception) {
            return LobbyCommandResult.failure("すでにロビーへ参加しています。");
        } catch (IllegalStateException exception) {
            return LobbyCommandResult.failure(
                    "ロビーがLOCKEDのため、参加者を変更できません。");
        }
    }

    /**
     * 管理者が現在オンラインのプレイヤーをロビーへ登録する。
     *
     * <p>本人による {@link #join(Participant)} と同じ受付規則を使うため、UUID重複と
     * LOCKED中の変更は同じように拒否される。</p>
     *
     * @param participant 管理者が追加するオンライン参加者
     * @return 追加結果
     */
    public synchronized LobbyCommandResult adminAdd(Participant participant) {
        LobbyCommandResult joined = join(participant);
        if (!joined.success()) {
            return joined;
        }
        return LobbyCommandResult.success(
                "管理者が" + participant.displayName() + "をロビーへ追加しました。参加者: "
                        + lobby.participantCount() + "人"
        );
    }

    /**
     * 管理者が指定したオンラインプレイヤー全員をロビーへ一括登録する。
     *
     * <p>WAITING以外では処理前に拒否するため、一部だけ追加されることはありません。
     * WAITING中の既登録UUIDは失敗ではなくスキップとして数えます。</p>
     *
     * @param onlineParticipants コマンド時点でオンラインの参加者一覧
     * @return 追加・既登録・失敗人数を含む一括操作結果
     */
    public synchronized LobbyCommandResult adminAddAll(
            List<Participant> onlineParticipants
    ) {
        Objects.requireNonNull(onlineParticipants, "onlineParticipants");
        if (lobby.state() != LobbyState.WAITING) {
            return LobbyCommandResult.failure(
                    "ロビーがLOCKEDのため、参加者を変更できません。"
            );
        }

        int added = 0;
        int alreadyRegistered = 0;
        int failed = 0;
        for (Participant participant : onlineParticipants) {
            if (participant == null) {
                failed++;
                continue;
            }
            try {
                lobby.join(participant);
                added++;
            } catch (IllegalArgumentException exception) {
                alreadyRegistered++;
            } catch (IllegalStateException exception) {
                // 状態確認後にロックされた場合も、例外を外へ出さず件数として報告します。
                failed++;
            }
        }
        return LobbyCommandResult.success(
                "オンライン一括追加: 追加" + added + "人 / 既登録" + alreadyRegistered
                        + "人 / 失敗" + failed + "人。参加者: "
                        + lobby.participantCount() + "人"
        );
    }

    /** プレイヤーをUUID基準で退出させる。 */
    public synchronized LobbyCommandResult leave(ParticipantId participantId) {
        Objects.requireNonNull(participantId, "participantId");
        if (lobby.state() != LobbyState.WAITING) {
            return LobbyCommandResult.failure(
                    "開始要求後のため、ロビーから退出できません。");
        }
        try {
            if (!lobby.leave(participantId)) {
                return LobbyCommandResult.failure("ロビーに参加していません。");
            }
            return LobbyCommandResult.success(
                    "ロビーから退出しました。参加者: "
                            + lobby.participantCount() + "人");
        } catch (IllegalStateException exception) {
            return LobbyCommandResult.failure(
                    "ロビーがLOCKEDのため、参加者を変更できません。");
        }
    }

    /** 現在の参加人数と論理状態を返す。 */
    public synchronized String statusMessage() {
        return "GAME-001ロビー: " + lobby.state()
                + " / 参加者 " + lobby.participantCount() + "人";
    }

    /** 次の試合用設定を変更できる開始前ロビーかを返します。 */
    public synchronized boolean isWaitingForParticipants() {
        return lobby.state() == LobbyState.WAITING;
    }

    /** 管理者表示用の変更不能な参加者一覧を返す。 */
    public synchronized List<Participant> participants() {
        return lobby.participants();
    }

    /**
     * 実開始処理へ要求を委譲する。
     *
     * <p>委譲先が事前検証で例外を返した場合、ロビーはWAITINGのままです。
     * 成功を返してもロビーを確定していなければ不正な実装として拒否します。</p>
     */
    public synchronized LobbyCommandResult requestStart() {
        if (lobby.state() != LobbyState.WAITING) {
            return LobbyCommandResult.failure("開始要求はすでに受理されています。");
        }
        int count = lobby.participantCount();
        if (count < MIN_PARTICIPANTS || count > MAX_PARTICIPANTS) {
            return LobbyCommandResult.failure(
                    "開始には2～20人の参加者が必要です。現在: " + count + "人");
        }

        try {
            startRequestHandler.requestStart(lobby);
            if (lobby.state() != LobbyState.LOCKED) {
                return LobbyCommandResult.failure(
                        "開始処理がロビーをLOCKEDへ確定しませんでした。");
            }
            return LobbyCommandResult.success(
                    "GAME-001の開始要求を受理しました。ロビーをLOCKEDにします。");
        } catch (Exception exception) {
            String detail = exception.getMessage();
            if (detail == null || detail.isBlank()) {
                detail = exception.getClass().getSimpleName();
            }
            return LobbyCommandResult.failure(
                    "GAME-001を開始できませんでした: " + detail);
        }
    }
}
