# minecraft_suifu_event

2〜20人向けMinecraftイベントを体系的に実装するためのFabric MODです。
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
- PGM-LBY-01: UUID参加受付、管理者追加、退出、2〜20人検証、2人・3人編成、
  仮編成と開始成功後のロック
- PGM-START-01: 確定済みロビーから36枠共有在庫、初期アイテム、
  共有体力20.0、空の脱出順位を原子的に生成し、全員の接続確認・
  型付き1000×1000設定・安全地点予約・分散配置を一括実行
- PGM-PLT-LBY-01: `/event join`、`/event leave`、`/event lobby status`、
  `/event admin lobby`、`/event admin add <player|all>`、
  `/event start shared-survival-reunion`のFabric接続
- PGM-CMP-01〜03: 同一ディメンション・実行者中心半径5ブロックの合流、
  同tick同順位、脱出グループのスペクテイター化、全組脱出・90分時間切れの終了保存
- PGM-RST-01: `FINISHED`チェックポイント、終了時の観戦復元、`/event reset`、
  同一ワールドでの第2戦・第3戦

新規試合は各参加者が`/event join`し、OPが`/event start shared-survival-reunion`を
実行する形です。開始時、通常在庫・装備・オフハンドを消去し、共有36枠の先頭へステーキ64個を
設定します。`keepInventory`はMODが開始時に有効化します。非OP参加者はサバイバル、OPの
ゲームモード・管理権限は維持します。

`/event escape`で合流を判定し、脱出組はスペクテイターになります。全組脱出または90分の
時間切れで`FINISHED`として保存します。時間切れ時の保存に失敗した場合は次tickで再試行します。
終了後はOPが`/event reset`を実行して次のロビーへ戻せます。停止・再起動後は`RECOVERING`で
待機し、`/event resume`で残り時間から再開できます。

このリリースはサーバー専用MODです。参加者はMinecraft Java Edition 1.21.4の通常クライアントで
接続でき、Fabric/CurseForgeのMOD ZIP配布は不要です。

| コマンド | 実行者 | 用途 |
|---|---|---|
| `/event join` / `/event leave` / `/event lobby status` | プレイヤー | 開始前ロビー |
| `/event admin lobby` / `/event admin groups` | OP | 参加者・グループ確認 |
| `/event admin add <player\|all>` | OP/コンソール | オンライン参加者をロビーへ追加 |
| `/event admin border here <size>` | スペクテイター中のOP | 現在地を中心に次試合の正方形WorldBorderを設定 |
| `/event start shared-survival-reunion` | OP | 2〜20人の試合開始 |
| `/event status` / `/event resume` | OP | 復旧状態の確認・再開 |
| `/event escape` | プレイヤー | 半径5ブロックでのグループ脱出 |
| `/event reset` | OP | `FINISHED`試合を消去して次ラウンドへ移行 |

`/event admin border here 1000` は、試合開始前にスペクテイターで陸地を探索してから
実行する。実行地点を中心とする1000×1000の範囲が次試合のWorldBorderと安全スポーン
探索範囲になる。試合中・復旧中には変更できない。

## ドキュメント

- [開発者・AI向けガイド](AGENTS.md)
- [GAME-001の決定事項](docs/requirements/game-001-decisions.md)
- [Minecraft企画の技術選定ガイド](docs/architecture/minecraft-extension-technology-selection.md)
- [企画候補台帳と次の企画の構成](docs/planning/README.md)
- [実装状況と次のレビューゲート](docs/development/implementation-status.md)
- [GAME-001の進捗と残時間](docs/development/game-001-progress-report.md)
- [GAME-001管理者運用マニュアル](docs/operations/admin-operations-manual.md)
- [Fabric実機プレイテスト手順書](docs/operations/game-001-playtest.md)
- [Fabric専用サーバー構築・運用手順](docs/operations/fabric-server-setup.md)
