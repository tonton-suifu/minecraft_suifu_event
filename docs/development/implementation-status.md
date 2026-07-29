# 実装状況

最終更新: 2026-07-26

| PGM | 内容 | 要件 | 状態 | 検証 |
|---|---|---|---|---|
| BUILD-01 | Gradle/Fabricマルチモジュール基盤 | 配布 | 実装済み | `test build`成功 |
| CORE-01 | 試合状態と試合ID | 複数試合 | 実装済み | JUnit |
| CORE-02 | UUID参加者管理 | 参加管理 | 実装済み | JUnit |
| CORE-03 | 90分タイマー | 制限時間 | 実装済み | JUnit |
| CORE-04 | 管理表示の共通契約 | 管理者表示 | 実装済み | JUnit |
| GRP-01 | 2人・3人グループ編成 | グループ | 実装済み | JUnit |
| GRP-02 | グループ所属管理 | 再接続 | 実装済み | JUnit |
| GRP-03 | 全グループ管理表示 | 管理者表示 | 実装済み | JUnit |
| LBY-01 | 参加・退出・二相開始確定・ロック | 開始前ロビー | 実装済み | JUnit |
| START-01 | 新規試合の在庫・体力・順位正本生成 | 開始処理 | 実装済み | JUnit |
| INV-01 | 36スロット共有正本 | 共有在庫 | 実装済み | JUnit |
| INV-02 | 変更直列化・競合修復 | 共有在庫 | 技術検証済み | JUnit・Fabricコンパイル |
| INV-03 | ステーキ64個の初期配布 | 初期化 | 実装済み | JUnit |
| RCV-01 | RECOVERING状態・残り時間復元 | 再起動復旧 | 実装済み | JUnit |
| RCV-02 | 試合全体チェックポイント・原子的保存 | 再起動復旧 | 実装済み | JUnit |
| RCV-03 | `/event resume`と20tick定期保存 | 再起動復旧 | 実装済み | JUnit・Fabricコンパイル |
| HLT-01 | 共有体力正本・直列化・同tick回復の1回集約 | 体力 | 実装済み | JUnit・Fabricコンパイル |
| HLT-02 | グループ死亡・死亡待ち | 死亡 | 実装済み | JUnit |
| HLT-03 | kill・respawn・再配置キュー | 死亡 | 実装済み | JUnit・Fabricコンパイル |
| SPN-01 | 地表限定の安全地点探索・観戦地点中心のWorldBorder設定 | 配置 | 実装済み | JUnit・Fabricコンパイル |
| PLT-INV-01 | Fabric共有在庫アダプター | 共有在庫 | 技術検証済み | コンパイル・MODロード |
| PLT-HLT-01 | setHealth・onDeath・joinフック | 体力・死亡 | 技術検証済み | JUnit・Mixin AP |
| PLT-RCV-01 | 試合全体NBT変換 | 再起動復旧 | 実装済み | JUnit・Fabricコンパイル |
| PLT-RCV-02 | 起動復旧・`/event resume`登録 | 再起動復旧 | 実装済み | JUnit・Fabricコンパイル |
| PLT-RCV-03 | 復旧正本・共有ランタイム・死亡キューの一括activation | 再起動復旧 | 実装済み | JUnit・Fabricコンパイル |
| PLT-ADM-01 | `/event status`・`/event admin groups` | 管理者表示 | 実装済み | Fabricコンパイル |
| PLT-LBY-01 | `/event join`・`leave`・ロビー表示・管理者追加 | 開始前ロビー | 実装済み | JUnit・Fabricコンパイル |
| PLT-START-01 | `/event start shared-survival-reunion` | 接続確認・1000×1000安全地点・初期化・開始保存 | 実装済み | JUnit・Fabricコンパイル |
| CMP-01 | 半径5ブロック・同一ディメンション合流判定 | 脱出 | 実装済み | JUnit |
| CMP-02 | 同tick同順位・脱出済みのスペクテイター化 | 順位・脱出 | 実装済み | JUnit・Fabricコンパイル |
| CMP-03 | 全組脱出・90分時間切れ・終了保存 | 試合終了 | 実装済み | JUnit・Fabricコンパイル |
| RST-01 | `FINISHED`永続化・観戦復元・`/event reset` | 第2戦・第3戦 | 実装済み | JUnit・Fabricコンパイル |

## 情報秘匿の実装

- `SEC-01`: 試合が`RUNNING`の間だけ、死亡メッセージ（`death.*`）と実績達成メッセージ（`chat.type.advancement.*`）の全体通知を抑止する。
- 通常チャット、管理メッセージ、試合終了後の通知は抑止しない。判定はJUnit、Minecraftへの接続は`PlayerManager.broadcast`へのFabric Mixinで行う。

## 現在の検証結果

- Java: Temurin 21.0.11
- Gradle Wrapper: 8.12.1
- Fabric Loom: 1.9.2
- 全体: 41テストスイート、217テスト、失敗0、エラー0、スキップ0
- 全モジュール: `.\gradlew.bat --no-problems-report test build`成功
- 配布JAR: `event-core`と`shared-survival-reunion`をネストJARとして同梱
- `event-core`とGAME-001内のFabric/Minecraft import: 0件
- 開発サーバー: EULA同意済み。Fabric Loader 0.19.3、Minecraft 1.21.4、
  Fabric API 0.119.4、GAME-001 MODのロード、ポート25565起動を確認
- クライアント接続: `TonTon_1234`の`127.0.0.1`からの認証・ログイン・正常切断を確認
- プレイヤーコマンド: `/event status`、`join`、`lobby status`、`admin lobby`、
  `start shared-survival-reunion`を実行。実行後も`EMPTY / WAITING / 1人`を維持し、
  1人の開始要求が状態を壊さず拒否されたことを確認
- コンソール確認: `/event status`=`EMPTY`、`/event admin lobby`=`WAITING / 0人`、
  FINISHED前の`/event reset`拒否を確認
- 管理者追加: `/event admin add <player>`と`/event admin add all`を登録し、
  オンライン0人の一括追加集計と2人未満の開始拒否を開発サーバーで確認
- 原子的保存層: primary/backup、世代番号、16MiB上限、SHA-256検証を確認
- 試合全体NBT: 参加者、所属、在庫、体力、死亡待ち、残り時間、順位を横断検証
- 復旧activation: 同一正本を共有在庫・共有体力・死亡キューへ順序保証して接続し、
  途中失敗時のロールバックと再試行を確認
- 安全スポーン: 型付き1000×1000設定とWorldBorderの交差、有限探索、危険ブロック除外、
  同一死亡トランザクション内の予約距離を実装
- 二相開始: 仮グループ編成中はWAITINGを維持し、参加者変更・古い計画・
  別ロビー計画を拒否して、事前検証成功後だけ同じGroupRegistryを正本化
- 開始トランザクション: 全参加者接続確認、安全地点予約、WorldBorder、通常在庫・装備・
  オフハンド初期化、ステーキ64個、`keepInventory`、初回保存を失敗復旧可能な単位で実行
- 完了処理: 半径5ブロックの脱出、競合順位、スペクテイター、全組脱出・90分時間切れ、
  保存失敗時の時間切れ再試行、`FINISHED`復旧、`/event reset`を実装
- Fabric Mixin: コンパイル時AP検証とMODロード成功。プレイヤー操作による適用確認待ち

## 次のレビューゲート

1. `TonTon_1234`で隔離Fabricサーバーへ接続し、プレイヤーコマンドを確認する。
2. 2人最小開始試験と10人代表結合試験で共有在庫・体力・死亡・脱出・順位・終了・復旧・リセットを確認する。
3. 配布物と運用手順を最終確認し、commit/pushする。
