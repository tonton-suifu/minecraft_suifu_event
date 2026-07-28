package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.lobby;

/**
 * GAME-001 の開始前ロビー状態。
 */
public enum LobbyState {
    /** 参加者の登録と退出を受け付ける状態。 */
    WAITING,

    /** グループを確定し、参加者一覧を変更できない状態。 */
    LOCKED
}
