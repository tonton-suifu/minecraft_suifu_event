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

現在の実装には次が含まれます。

- PGM-CORE-01〜04: 試合状態、参加者、管理表示、90分タイマー
- PGM-GRP-01〜03: 2人・3人グループ編成と管理者向け所属表示
- PGM-INV-01〜03: 通常36枠だけを対象にした共有在庫の純Java正本
- PGM-RCV-01〜02: `RECOVERING`、残り時間の一時停止・復元、
  破損検知とバックアップを備えた原子的保存層
- PGM-PLT-INV-01: Fabricのプレイヤー在庫と共有正本を接続する技術検証
- PGM-HLT-01〜03: 共有体力、グループ死亡、未接続者の死亡待ち、
  tick境界でのkill・respawn・再配置キュー
- PGM-PLT-RCV-01〜02: 試合全体NBT、起動時の`RECOVERING`復元、
  `/event resume`、20tickごとの定期保存
- PGM-SPN-01: 1000×1000の設定範囲とWorldBorder内から行う有限回の
  安全地点探索
- PGM-PLT-RCV-03: 復旧正本、共有在庫、共有体力、死亡待ち、
  安全スポーンを一括で有効化するFabricブリッジ
- PGM-LBY-01: UUID参加受付、退出、10〜20人検証、2人・3人編成、
  開始確定後のロック

復旧チェックポイントがある場合は起動直後に`RECOVERING`で待機し、管理者の
`/event resume`で残り時間から再開できます。`/event status`で復旧状態と残り時間、
`/event admin groups`で有効化済みの全グループ構成を管理者本人だけが確認できます。
次の実装ゲートは、ロビーのFabricコマンド接続、開始処理、初回チェックポイント生成です。

## ドキュメント

- [開発者・AI向けガイド](AGENTS.md)
- [GAME-001の決定事項](docs/requirements/game-001-decisions.md)
- [実装状況と次のレビューゲート](docs/development/implementation-status.md)
