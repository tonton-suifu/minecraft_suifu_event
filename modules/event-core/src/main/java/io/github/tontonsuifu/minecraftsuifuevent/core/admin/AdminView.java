package io.github.tontonsuifu.minecraftsuifuevent.core.admin;

import java.util.List;
import java.util.Objects;

/**
 * 管理者本人へ表示する変更不能な情報モデル。
 *
 * @param title 表示タイトル
 * @param lines 表示行
 */
public record AdminView(String title, List<String> lines) {

    public AdminView {
        Objects.requireNonNull(title, "title");
        lines = List.copyOf(Objects.requireNonNull(lines, "lines"));
    }
}
