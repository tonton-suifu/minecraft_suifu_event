package io.github.tontonsuifu.minecraftsuifuevent.fabric.lobby;

import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.lobby.SharedSurvivalLobby;

/**
 * ロビーと、今後実装する試合開始処理との境界。
 *
 * <p>実装は{@link SharedSurvivalLobby#prepareStart(java.util.random.RandomGenerator)}
 * で仮編成し、接続確認や安全地点探索などの失敗し得る事前検証を終えてから
 * {@link SharedSurvivalLobby#commitStart(
 * io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.lobby.SharedSurvivalStartPlan)}
 * を呼んでください。事前検証に失敗した場合は、ロビーをWAITINGのまま
 * 例外を送出します。</p>
 */
@FunctionalInterface
public interface StartRequestHandler {

    /**
     * GAME-001の開始を要求する。
     *
     * @param lobby 開始要求対象。開始成功時は同じインスタンスを確定する
     * @throws Exception 開始要求を受理できない場合
     */
    void requestStart(SharedSurvivalLobby lobby) throws Exception;
}
