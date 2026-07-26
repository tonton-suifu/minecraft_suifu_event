package io.github.tontonsuifu.minecraftsuifuevent.fabric;

import net.fabricmc.api.ModInitializer;

/**
 * Minecraft Suifu Event MODの起動地点。
 *
 * <p>ゲーム機能は段階的に接続するため、初期実装ではFabric Loaderから
 * 正常にロードできる最小のエントリーポイントだけを提供する。</p>
 */
public final class MinecraftEventMod implements ModInitializer {

    @Override
    public void onInitialize() {
        // PGM-PLT-01でコマンドとサーバーイベントを接続する。
    }
}
