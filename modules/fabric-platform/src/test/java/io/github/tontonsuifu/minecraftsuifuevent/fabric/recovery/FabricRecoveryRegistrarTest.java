package io.github.tontonsuifu.minecraftsuifuevent.fabric.recovery;

import io.github.tontonsuifu.minecraftsuifuevent.fabric.start.NewGameRuntimeStartResult;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FabricRecoveryRegistrarTest {

    @Test
    void classifiesPostStartRecoveringStateAsRecoveringFailure() {
        NewGameRuntimeStartResult result = FabricRecoveryRegistrar.startFailureResult(
                RecoveryRuntimeStatus.RECOVERING,
                "初期ランタイムの有効化に失敗しました"
        );

        assertEquals(
                NewGameRuntimeStartResult.Status.RECOVERING_FAILURE,
                result.status()
        );
    }

    @Test
    void classifiesNonRecoveringStateAsEmptyFailure() {
        NewGameRuntimeStartResult result = FabricRecoveryRegistrar.startFailureResult(
                RecoveryRuntimeStatus.EMPTY,
                "開始できません"
        );

        assertEquals(NewGameRuntimeStartResult.Status.EMPTY_FAILURE, result.status());
    }
}
