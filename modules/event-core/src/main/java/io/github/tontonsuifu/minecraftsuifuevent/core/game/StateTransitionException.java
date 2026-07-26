package io.github.tontonsuifu.minecraftsuifuevent.core.game;

/**
 * 許可されていない試合状態遷移が要求されたことを示す。
 */
public final class StateTransitionException extends IllegalStateException {

    /**
     * 遷移元と遷移先を含む例外を生成する。
     *
     * @param current 現在状態
     * @param requested 要求された状態
     */
    public StateTransitionException(GameState current, GameState requested) {
        super("状態を " + current + " から " + requested + " へ遷移できません");
    }
}
