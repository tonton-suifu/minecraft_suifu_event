package io.github.tontonsuifu.minecraftsuifuevent.fabric.lobby;

/**
 * Minecraftに依存しないロビー操作結果。
 *
 * @param success 成功した場合はtrue
 * @param message プレイヤーまたは管理者へ表示する日本語メッセージ
 */
public record LobbyCommandResult(boolean success, String message) {

    public static LobbyCommandResult success(String message) {
        return new LobbyCommandResult(true, message);
    }

    public static LobbyCommandResult failure(String message) {
        return new LobbyCommandResult(false, message);
    }
}
