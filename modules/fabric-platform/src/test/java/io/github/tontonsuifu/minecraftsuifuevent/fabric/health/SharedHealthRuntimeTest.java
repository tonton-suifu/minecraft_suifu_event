package io.github.tontonsuifu.minecraftsuifuevent.fabric.health;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

class SharedHealthRuntimeTest {

    @AfterEach
    void uninstallRuntime() {
        SharedHealthRuntime.uninstall();
    }

    @Test
    void 未インストール中のMixin通知は安全なnoOpになる() {
        assertDoesNotThrow(() ->
                SharedHealthRuntime.afterVanillaHealthChanged(null));
        assertDoesNotThrow(() ->
                SharedHealthRuntime.afterDeathConfirmed(null));
        assertDoesNotThrow(() ->
                SharedHealthRuntime.restoreOnJoin(null));
    }
}
