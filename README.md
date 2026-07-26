# minecraft_suifu_event

10〜20人向けMinecraftイベントを体系的に実装するためのFabric MODです。
最初の企画は「共有サバイバル合流ゲーム」です。

## 対象環境

- Minecraft Java Edition 1.21.4
- Java 21
- Fabric Loader 0.19.3
- Fabric API 0.119.4+1.21.4
- Fabric Loom 1.9.2
- Gradle 8.12.1

Minecraft、Yarn、Loader、Fabric API、Loom、Gradleは、検証済みの上記バージョンへ
固定しています。`fabric-platform`だけに`net.fabricmc.fabric-loom`を適用し、
共通ゲーム基盤はFabricやMinecraftへ依存させません。

## モジュール

```text
event-core
   ↑
shared-survival-reunion
   ↑
fabric-platform
```

- `event-core`: FabricやMinecraftに依存しない共通ゲーム基盤
- `shared-survival-reunion`: GAME-001固有ルール
- `fabric-platform`: Fabricとゲームロジックの接続、配布JAR生成

## ビルド

Gradle Wrapperを生成した後、次を実行します。

```powershell
.\gradlew.bat clean test
.\gradlew.bat build
.\gradlew.bat :fabric-platform:runServer
```

現在の初期実装にはPGM-CORE-01〜04とPGM-GRP-01〜03が含まれます。

## ドキュメント

- [開発者・AI向けガイド](AGENTS.md)
- [GAME-001の決定事項](docs/requirements/game-001-decisions.md)
- [実装状況と次のレビューゲート](docs/development/implementation-status.md)
