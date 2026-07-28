package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.completion;

import java.util.Objects;

/**
 * 終了済みラウンドの不変情報。
 *
 * @param reason 終了理由
 * @param finishedAtTick 終了tick
 */
public record RoundConclusion(RoundEndReason reason, long finishedAtTick) {

    public RoundConclusion {
        Objects.requireNonNull(reason, "reason");
        if (finishedAtTick < 0) {
            throw new IllegalArgumentException("finishedAtTickは0以上である必要があります");
        }
    }
}
