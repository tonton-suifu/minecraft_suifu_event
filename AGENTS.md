# AGENTS.md

このリポジトリは、10〜20人向けMinecraftイベントを複数実装するための
Fabric 1.21.4プロジェクトです。最初の企画はGAME-001「共有サバイバル合流」です。

## 最初に読むファイル

1. `README.md`
2. `docs/requirements/game-001-decisions.md`
3. `docs/architecture/minecraft-extension-technology-selection.md`
4. `docs/operations/admin-operations-manual.md`
5. `docs/development/implementation-status.md`
6. 変更対象モジュールのテスト

## 変更してはいけない環境

- `C:\MinecraftServer\1.21.4` は既存のPaper環境であり、このリポジトリから変更しない。
- Fabricの実運用環境は将来 `C:\MinecraftServer\fabric-1.21.4` として別に作成する。
- 開発中の `run/` はGradleが生成する使い捨て検証環境として扱う。

## モジュール境界

- `event-core`: Fabric/Minecraftに依存しない共通の試合基盤。
- `games/shared-survival-reunion`: GAME-001固有の純Javaルール。
- `fabric-platform`: Fabricイベント、コマンド、Minecraft型との変換。

共通化できる処理を`fabric-platform`へ直接書かないでください。
逆に、Minecraft APIの型を`event-core`やゲームルールへ持ち込まないでください。

## 実装規約

- Java 21を使用する。
- 公開型・不変条件・再入防止には日本語Javadocまたは日本語コメントを付ける。
- プレイヤーの同一性は表示名ではなくUUIDで判定する。
- コレクションを外部へ返すときは変更不能なスナップショットにする。
- 仕様変更時は要件、テスト、`implementation-status.md`を同時に更新する。
- 実装担当とレビュー担当を分離し、レビューでは要件IDとの対応を確認する。

## 検証

```powershell
.\gradlew.bat --no-problems-report test build
```

Windowsでリポジトリの親パスに日本語が含まれる場合、Gradle 8.12.1のテスト
ワーカーがクラスを発見できないことがあります。その場合は一時ドライブへ
割り当てて同じコマンドを実行します。

```powershell
subst S: <このリポジトリの絶対パス>
Set-Location S:\
.\gradlew.bat --no-problems-report --no-daemon test build
subst S: /D
```

配布前には`fabric-platform`の通常JARに`META-INF/jars/event-core-*.jar`と
`META-INF/jars/shared-survival-reunion-*.jar`が含まれることも確認します。
