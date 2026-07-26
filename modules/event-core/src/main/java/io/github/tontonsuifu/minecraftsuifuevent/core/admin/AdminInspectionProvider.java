package io.github.tontonsuifu.minecraftsuifuevent.core.admin;

/**
 * 管理表示の読み取り専用スナップショットを提供する共通契約。
 *
 * <p>権限判定と送信先の制御はプラットフォーム層の責務であり、
 * この契約は表示内容の生成だけを扱う。</p>
 */
@FunctionalInterface
public interface AdminInspectionProvider {

    /**
     * 現在の管理表示スナップショットを生成する。
     *
     * @return 変更不能な管理表示
     */
    AdminView inspect();
}
