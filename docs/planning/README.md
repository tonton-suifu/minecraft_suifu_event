# 企画管理

このディレクトリは、実装を始める前のゲーム企画を記録・比較する場所です。
確定した企画だけを`modules`へ追加します。思いつき段階の案でソース構成を増やさないため、
まずは[企画候補台帳](game-candidates.md)に一行追加します。

## 次の企画を始めるときの構成

`GAME-002`を例にすると、次のように分けます。`game-slug`は英小文字とハイフンを使った、
企画名を表す一意の名前です。

```text
minecraft_suifu_event/
├─ docs/
│  ├─ planning/
│  │  └─ game-candidates.md              # 企画候補と採否
│  ├─ requirements/
│  │  └─ game-002-decisions.md           # 決定したルール・変更履歴
│  ├─ development/
│  │  └─ game-002-progress-report.md     # 実装状況と残タスク
│  └─ operations/
│     └─ game-002-playtest.md            # 実機テスト・運用手順
├─ modules/
│  ├─ event-core/                        # 全企画で再利用する純Java基盤
│  ├─ games/
│  │  ├─ shared-survival-reunion/        # GAME-001固有の純Javaルール
│  │  └─ game-002-slug/                  # GAME-002固有の純Javaルール
│  └─ fabric-platform/
│     └─ .../fabric/game002/             # GAME-002のFabric連携層
└─ README.md                              # 全体の入口と企画一覧
```

## 作成順

1. `docs/planning/game-candidates.md`に、目的・想定人数・採否・理由を記録する。
2. 採用後に`docs/requirements/game-XXX-decisions.md`を作り、変更してはいけないルールを確定する。
3. `modules/games/<game-slug>`へ、Minecraft/Fabricに依存しないゲームルールを実装する。
4. `modules/fabric-platform`に、その企画専用のイベント登録・コマンド・Minecraft API連携を追加する。
5. 実機テスト前に進捗報告とテスト手順を作り、`README.md`からリンクする。

共有できる処理は`event-core`へ置きます。ただし、別企画で本当に再利用することが確認できるまでは、
企画固有モジュールに置きます。Minecraft/Fabricの型を`event-core`や`modules/games`へ持ち込まない規則は、
GAME-001と同じです。

## 企画を見送る場合

候補台帳の状態を`見送り`に変え、理由と判断日を残します。作成済みの実装や運用資料がある場合も、
削除ではなく該当GAME番号の資料へ「見送り」と記録して履歴を残します。
