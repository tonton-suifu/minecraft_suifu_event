package io.github.tontonsuifu.minecraftsuifuevent.fabric.completion;

import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.completion.EscapeAttemptResult;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.completion.EscapeAttemptStatus;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupId;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.recovery.EscapeRankingEntry;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EscapeResultMessagesTest {

    @Test
    void 成功時は順位を日本語で通知する() {
        EscapeAttemptResult result = new EscapeAttemptResult(
                EscapeAttemptStatus.ESCAPED,
                Optional.of(new EscapeRankingEntry(
                        new GroupId(UUID.randomUUID()),
                        2,
                        100
                ))
        );

        EscapeCommandResult message = EscapeResultMessages.from(result);

        assertTrue(message.success());
        assertEquals("脱出に成功しました。順位は第2位です。", message.message());
    }

    @Test
    void オフラインメンバーは欠員として通知する() {
        EscapeAttemptResult result = new EscapeAttemptResult(
                EscapeAttemptStatus.MISSING_MEMBER,
                Optional.empty()
        );

        EscapeCommandResult message = EscapeResultMessages.from(result);

        assertFalse(message.success());
        assertEquals(
                "グループ全員がオンラインでなければ脱出できません。",
                message.message()
        );
    }

    @Test
    void 距離超過は半径5マスを案内する() {
        EscapeAttemptResult result = new EscapeAttemptResult(
                EscapeAttemptStatus.OUT_OF_RANGE,
                Optional.empty()
        );

        EscapeCommandResult message = EscapeResultMessages.from(result);

        assertFalse(message.success());
        assertEquals(
                "コマンド実行者を中心とする半径5マス以内に全員で集まってください。",
                message.message()
        );
    }
}
