package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.completion;

/** 合流・脱出判定の結果種別。 */
public enum EscapeAttemptStatus {
    ESCAPED,
    ROUND_MISMATCH,
    UNKNOWN_GROUP,
    EXECUTOR_NOT_IN_GROUP,
    MISSING_MEMBER,
    OTHER_GROUP_MEMBER,
    DIMENSION_MISMATCH,
    OUT_OF_RANGE,
    ALREADY_ESCAPED,
    TICK_REGRESSION,
    ROUND_FINISHED
}
