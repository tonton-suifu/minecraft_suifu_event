package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group;

import java.util.Objects;
import java.util.UUID;

/**
 * ラウンド内のグループを識別するID。
 *
 * <p>表示名や所属順を識別子にすると、名前変更や表示順の変更で参照が壊れるため、
 * 永続化しやすいUUIDを値として持つ。</p>
 *
 * @param value グループUUID
 */
public record GroupId(UUID value) {

    public GroupId {
        Objects.requireNonNull(value, "value");
    }
}
