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
| LBY-01 | 参加・退出・開始確定・ロック | 開始前ロビー | 実装済み | JUnit |
| INV-01 | 36スロット共有正本 | 共有在庫 | 実装済み | JUnit |
| INV-02 | 変更直列化・競合修復 | 共有在庫 | 技術検証済み | JUnit・Fabricコンパイル |
| INV-03 | ステーキ64個の初期配布 | 初期化 | 実装済み | JUnit |
| RCV-01 | RECOVERING状態・残り時間復元 | 再起動復旧 | 実装済み | JUnit |
| RCV-02 | 試合全体チェックポイント・原子的保存 | 再起動復旧 | 実装済み | JUnit |
| RCV-03 | `/event resume`と20tick定期保存 | 再起動復旧 | 実装済み | JUnit・Fabricコンパイル |
| HLT-01 | 共有体力正本・直列化 | 体力 | 実装済み | JUnit |
| HLT-02 | グループ死亡・死亡待ち | 死亡 | 実装済み | JUnit |
| HLT-03 | kill・respawn・再配置キュー | 死亡 | 実装済み | JUnit・Fabricコンパイル |
| SPN-01 | 設定範囲・WorldBorder内の安全地点探索 | 配置 | 実装済み | JUnit・Fabricコンパイル |
| PLT-INV-01 | Fabric共有在庫アダプター | 共有在庫 | 技術検証済み | コンパイル・MODロード |
| PLT-HLT-01 | setHealth・onDeath・joinフック | 体力・死亡 | 技術検証済み | JUnit・Mixin AP |
| PLT-RCV-01 | 試合全体NBT変換 | 再起動復旧 | 実装済み | JUnit・Fabricコンパイル |
| PLT-RCV-02 | 起動復旧・`/event resume`登録 | 再起動復旧 | 実装済み | JUnit・Fabricコンパイル |
| PLT-RCV-03 | 復旧正本・共有ランタイム・死亡キューの一括activation | 再起動復旧 | 実装済み | JUnit・Fabricコンパイル |
| PLT-ADM-01 | `/event status`・`/event admin groups` | 管理者表示 | 実装済み | Fabricコンパイル |

## 現在の検証結果

- Java: Temurin 21.0.11
- Gradle Wrapper: 8.12.1
- Fabric Loom: 1.9.2
- PGM-CORE: 7テストスイート、42テスト、失敗0
- PGM-GAME-001: 10テストスイート、55テスト、失敗0
- PGM-FABRIC: 10テストスイート、39テスト、失敗0
- 全体: 27テストスイート、136テスト、失敗0
- 全モジュール: `test build`成功
- 配布JAR: `event-core`と`shared-survival-reunion`をネストJARとして同梱
- `event-core`とGAME-001内のFabric/Minecraft import: 0件
- 開発サーバー: Fabric Loader 0.19.3、Minecraft 1.21.4、MODのロード成功
- 原子的保存層: primary/backup、世代番号、16MiB上限、SHA-256検証を確認
- 試合全体NBT: 参加者、所属、在庫、体力、死亡待ち、残り時間、順位を横断検証
- 復旧activation: 同一正本を共有在庫・共有体力・死亡キューへ順序保証して接続し、
  途中失敗時のロールバックと再試行を確認
- 安全スポーン: 1000×1000とWorldBorderの交差、有限探索、危険ブロック除外、
  同一死亡トランザクション内の予約距離を実装
- Fabric Mixin: コンパイル時AP検証済み。EULA未同意のため実サーバー適用は未検証

## 次のレビューゲート

1. 実装済みロビーの参加受付・退出・ロックをFabricコマンドへ接続する。
2. 開始時のグループ編成、在庫初期化、ステーキ配布、分散配置を一括処理する。
3. 開始成功時に90分タイマーと初回チェックポイントを生成する。
4. 全グループ脱出・時間切れ・リセットを実ゲームランタイムへ接続する。
5. EULA同意後の隔離開発サーバーでMixin、kill、respawn、NBTを結合試験する。
