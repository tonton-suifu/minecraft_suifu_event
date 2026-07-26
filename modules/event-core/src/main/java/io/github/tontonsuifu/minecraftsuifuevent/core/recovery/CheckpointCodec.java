package io.github.tontonsuifu.minecraftsuifuevent.core.recovery;

import java.io.IOException;

/**
 * ゲーム状態と永続化用バイト列を相互変換します。
 *
 * <p>実装はFabricやMinecraftの型に依存せず、復号時に入力配列を保持しないでください。
 * また、{@code T}には不変な値オブジェクトを使用してください。Javaのジェネリクスでは任意の
 * {@code T}を複製できないため、復旧結果が返す状態の防御性はこの不変条件で保証します。</p>
 *
 * @param <T> チェックポイントとして保存するゲーム状態の型
 */
public interface CheckpointCodec<T> {
    /**
     * 現在のゲーム状態を保存可能なバイト列へ変換します。
     */
    byte[] encode(T checkpoint) throws IOException;

    /**
     * 保存済みバイト列からゲーム状態を復元します。
     */
    T decode(byte[] payload) throws IOException;
}
