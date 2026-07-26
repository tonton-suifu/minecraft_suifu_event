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
| INV-01以降 | 36スロット共有在庫 | 共有在庫 | 未着手 | 未実施 |
| HLT-01以降 | 共有体力・グループ死亡 | 体力・死亡 | 未着手 | 未実施 |
| SPN-01以降 | 安全なランダム配置 | 配置 | 未着手 | 未実施 |
| PLT-01以降 | Fabricイベント・コマンド接続 | 運営 | 未着手 | 未実施 |

## 現在の検証結果

- Java: Temurin 21.0.11
- Gradle Wrapper: 8.12.1
- Fabric Loom: 1.9.2
- PGM-CORE: 5テストスイート、15テスト、失敗0
- PGM-GRP: 3テストスイート、9テスト、失敗0
- 全モジュール: `test build`成功
- 配布JAR: `event-core`と`shared-survival-reunion`をネストJARとして同梱
- `event-core`とGAME-001内のFabric/Minecraft import: 0件
- 開発サーバー: Fabric Loader 0.19.3、Minecraft 1.21.4、MODのロード成功

## 次のレビューゲート

1. 通常インベントリ36スロットだけを共有し、装備・オフハンドを除外する。
2. 同一tick内の変更を1回だけ確定し、複製・消失を起こさない。
3. FabricのMinecraft型と共有在庫の純Javaモデルを分離する。
4. 切断・再接続時に共有在庫の正本を再適用する。
