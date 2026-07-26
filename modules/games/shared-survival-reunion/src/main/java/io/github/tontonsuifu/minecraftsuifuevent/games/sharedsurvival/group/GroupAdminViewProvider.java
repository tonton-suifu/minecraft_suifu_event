package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group;

import io.github.tontonsuifu.minecraftsuifuevent.core.admin.AdminInspectionProvider;
import io.github.tontonsuifu.minecraftsuifuevent.core.admin.AdminView;

import java.util.List;
import java.util.Objects;

/**
 * 管理者向けに全グループ構成を読み取り専用表示へ変換する。
 *
 * <p>このクラスは権限を判断しない。権限確認と実行者本人だけへの送信を
 * Fabricプラットフォーム層で済ませてから呼ぶことで、表示生成と配送を分離する。</p>
 */
public final class GroupAdminViewProvider implements AdminInspectionProvider {
    private static final String TITLE = "共有サバイバル: 全グループ構成";

    private final GroupRegistry groupRegistry;

    public GroupAdminViewProvider(GroupRegistry groupRegistry) {
        this.groupRegistry = Objects.requireNonNull(groupRegistry, "groupRegistry");
    }

    /**
     * 全グループのID、人数、メンバー名を含む管理表示を生成する。
     *
     * @return 変更不能な管理表示
     */
    @Override
    public AdminView inspect() {
        List<String> lines = groupRegistry.groups().stream()
                .map(GroupAdminViewProvider::renderGroup)
                .toList();
        return new AdminView(TITLE, lines);
    }

    private static String renderGroup(PlayerGroup group) {
        String memberNames = group.members().stream()
                .map(member -> member.displayName())
                .reduce((left, right) -> left + ", " + right)
                .orElseThrow();
        return "%s (%d人): %s".formatted(
                group.id().value(),
                group.members().size(),
                memberNames);
    }
}
