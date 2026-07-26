package io.github.tontonsuifu.minecraftsuifuevent.core.admin;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AdminViewTest {

    @Test
    @DisplayName("管理表示は元の表示行変更から独立した変更不能スナップショットである")
    void ownsImmutableLineSnapshot() {
        List<String> source = new ArrayList<>(List.of("状態: WAITING"));
        AdminView view = new AdminView("イベント状態", source);
        AdminInspectionProvider provider = () -> view;

        source.clear();

        assertEquals(List.of("状態: WAITING"), provider.inspect().lines());
        assertThrows(UnsupportedOperationException.class, () -> view.lines().add("参加者: 10"));
    }
}
