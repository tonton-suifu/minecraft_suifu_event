package io.github.tontonsuifu.minecraftsuifuevent.core.game;

import java.util.Objects;

/**
 * 1試合分の識別子と進行状態を管理する。
 *
 * <p>状態の書き換えは{@link #transitionTo(GameState)}だけに限定する。
 * これにより、開始処理の途中でRUNNINGへ飛ぶなどの不整合を防ぐ。</p>
 */
public final class GameSession {
    private final GameSessionId id;
    private GameState state;

    /**
     * 新しい試合IDを採番してWAITING状態の試合を生成する。
     */
    public GameSession() {
        this(GameSessionId.create());
    }

    /**
     * WAITING状態の試合を生成する。
     *
     * @param id 試合ID
     */
    public GameSession(GameSessionId id) {
        this(id, GameState.WAITING);
    }

    private GameSession(GameSessionId id, GameState initialState) {
        this.id = Objects.requireNonNull(id, "id");
        this.state = Objects.requireNonNull(initialState, "initialState");
    }

    /**
     * 保存済みチェックポイントから復旧する試合を生成する。
     *
     * <p>通常のコンストラクタと分離することで、チェックポイントのない新規試合が
     * 誤って復旧待機状態になることを防ぐ。生成後は管理者が再開またはリセットを選ぶ。</p>
     *
     * @param id 保存されていた試合ID
     * @return 復旧待機状態の試合
     */
    public static GameSession restoreForRecovery(GameSessionId id) {
        return new GameSession(id, GameState.RECOVERING);
    }

    /**
     * 終了済みチェックポイントから、再開不能な終了状態を復元します。
     *
     * @param id 保存されていた試合ID
     * @return FINISHED状態の試合
     */
    public static GameSession restoreFinished(GameSessionId id) {
        return new GameSession(id, GameState.FINISHED);
    }

    /**
     * 試合IDを返す。
     *
     * @return 試合ID
     */
    public GameSessionId id() {
        return id;
    }

    /**
     * 現在状態を返す。
     *
     * @return 現在状態
     */
    public synchronized GameState state() {
        return state;
    }

    /**
     * 状態遷移規則を検証して次の状態へ進める。
     *
     * <p>判定と更新を同じ同期区間で行う。時間切れと全組脱出が同時に届いても、
     * RUNNINGからFINISHEDへの遷移を一度だけ成立させるためである。</p>
     *
     * @param next 遷移先
     * @throws StateTransitionException 遷移が許可されていない場合
     */
    public synchronized void transitionTo(GameState next) {
        Objects.requireNonNull(next, "next");
        if (!state.canTransitionTo(next)) {
            throw new StateTransitionException(state, next);
        }
        state = next;
    }
}
