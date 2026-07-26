package io.github.tontonsuifu.minecraftsuifuevent.core.game;

import java.util.Set;

/**
 * 試合の進行状態を表す。
 *
 * <p>状態遷移を列挙型へ集約し、呼び出し側が順序を迂回して
 * 不完全な試合を開始することを防ぐ。</p>
 */
public enum GameState {
    WAITING,
    COUNTDOWN,
    RUNNING,
    RECOVERING,
    FINISHED;

    private static final Set<Transition> ALLOWED_TRANSITIONS = Set.of(
            new Transition(WAITING, COUNTDOWN),
            new Transition(COUNTDOWN, WAITING),
            new Transition(COUNTDOWN, RUNNING),
            new Transition(RUNNING, FINISHED),
            new Transition(RECOVERING, RUNNING),
            new Transition(RECOVERING, WAITING),
            new Transition(FINISHED, WAITING)
    );

    /**
     * 指定状態への遷移が許可されるかを返す。
     *
     * @param next 遷移先
     * @return 許可される場合はtrue
     */
    public boolean canTransitionTo(GameState next) {
        return next != null && ALLOWED_TRANSITIONS.contains(new Transition(this, next));
    }

    private record Transition(GameState from, GameState to) {
    }
}
