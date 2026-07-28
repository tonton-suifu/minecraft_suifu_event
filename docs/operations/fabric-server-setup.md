# GAME-001 Fabric サーバー構築・運用手順

最終更新: 2026-07-26

GAME-001「共有サバイバル合流ゲーム」用の Fabric サーバーを、既存の Paper サーバーと完全に分離して構築・運用する手順です。

起動・停止、通常のMinecraft管理コマンド、`/event`コマンド、試合当日の進行、障害復旧は
[GAME-001管理者運用マニュアル](admin-operations-manual.md)へ集約しています。ここではFabric環境の構築を扱います。

> **Paper 環境 `C:\MinecraftServer\1.21.4` は変更しません。** Fabric 用の新しい配置先は `C:\MinecraftServer\fabric-1.21.4` です。既存のワールドやファイルも移動・削除しません。

## 1. このリリースの構成

| 項目 | 固定値 |
|---|---|
| Minecraft Java Edition | 1.21.4 |
| Java | 21 |
| Fabric Loader | 0.19.3 |
| Fabric API | 0.119.4+1.21.4 |
| GAME-001 MOD | `fabric-platform-0.1.0-SNAPSHOT.jar` |

この MOD は `fabric.mod.json` の `environment: "server"` として作られた**サーバー専用 MOD**です。今回の GAME-001 を遊ぶ参加者は、原則として Minecraft Java 1.21.4 の通常クライアントだけで接続できます。Fabric Loader、Fabric API、CurseForge プロファイル ZIP を参加者へ配布する必要はありません。

将来、参加者の画面やキー操作にも機能を追加する**クライアント MOD**を導入する場合だけ、対応する Minecraft/Fabric Loader/MOD 一式を含む CurseForge プロファイル ZIP を作り、サーバーと同じ MOD バージョンを配布します。サーバー専用 MOD とクライアント MOD を混在させないことが、参加手順を簡単に保つ基準です。

## 2. 事前準備

1. Java 21 を入れ、PowerShell で `java -version` が 21 系を示すことを確認します。
2. [Fabric 公式サイト](https://fabricmc.net/use/server/) から Fabric Installer を取得します。
3. リポジトリのルートで配布 JAR を作ります。Windows の日本語を含むパスで Gradle が失敗する場合は `AGENTS.md` の案内どおり、短いドライブ文字を一時的に割り当てて実行します。

   ```powershell
   .\gradlew.bat --no-problems-report test build
   ```

4. 配布対象は次の通常 JAR です。`-sources.jar` は配布・導入しません。

   ```text
   modules\fabric-platform\build\libs\fabric-platform-0.1.0-SNAPSHOT.jar
   ```

5. 配布前に、ゲーム MOD 内へ共通モジュールが同梱されていることを確認します。

   ```powershell
   jar tf modules\fabric-platform\build\libs\fabric-platform-0.1.0-SNAPSHOT.jar |
     Select-String 'META-INF/jars/(event-core|shared-survival-reunion)-.*\.jar'
   ```

   `event-core-*.jar` と `shared-survival-reunion-*.jar` の 2 件が出ることを確認します。出ない JAR は導入せず、ビルド設定を修正します。

## 3. Fabric 専用サーバーの作成

以下の操作はすべて `C:\MinecraftServer\fabric-1.21.4` に対して行います。Paper のディレクトリを作業場所にしたり、そこから JAR をコピーしたりしません。

1. PowerShell を開き、Fabric 用フォルダーへ移動します。まだ無ければ、運用者が作成します。

   ```powershell
   New-Item -ItemType Directory -Force C:\MinecraftServer\fabric-1.21.4
   Set-Location C:\MinecraftServer\fabric-1.21.4
   ```

2. ダウンロードした Fabric Installer JAR をこのフォルダーへ置き、プロジェクトで固定した Loader を指定してサーバーを導入します。Installer JAR のファイル名はダウンロードした版に合わせて読み替えます。

   ```powershell
   java -jar .\fabric-installer-<installer-version>.jar server `
     -mcversion 1.21.4 -loader 0.19.3 -downloadMinecraft
   ```

3. 最初の起動を一度だけ行い、`eula.txt` と `server.properties` を生成します。

   ```powershell
   java -Xms2G -Xmx6G -jar .\fabric-server-launch.jar nogui
   ```

4. 表示された Minecraft EULA を**運用者本人が**確認します。同意する場合だけ `eula.txt` の `eula=false` を `eula=true` に変更します。AI や自動スクリプトが代わりに同意してはいけません。

5. `mods` フォルダーに、次の 2 ファイルを配置します。

   ```text
   fabric-api-0.119.4+1.21.4.jar
   fabric-platform-0.1.0-SNAPSHOT.jar
   ```

   Fabric API はサーバー側の依存関係です。`event-core` と `shared-survival-reunion` は GAME-001 JAR に同梱済みなので、別途 `mods` に入れてはいけません。

6. 初回起動で生成された `server.properties` で、少なくとも次を確認します。変更時はサーバーを停止してから再起動します。特に `pvp=true` は起動後の生成ファイルで再確認します。

   ```properties
   pvp=true
   white-list=true
   enforce-whitelist=true
   online-mode=true
   ```

   その後、サーバーコンソールで管理者と参加者をホワイトリストへ追加します。

   ```text
   whitelist add <Minecraftプレイヤー名>
   op <管理者のMinecraftプレイヤー名>
   ```

`op` は必要な管理者だけに付与します。ゲーム中、管理者は観察や救済のためにゲームモード変更・テレポートを行えますが、`/give` やクリエイティブによるアイテム生成は原則使いません。

`keepInventory` は `server.properties` の設定項目ではありません。GAME-001 は試合開始時に MOD がゲームルールを有効化し、死亡時にアイテムをドロップしない仕様です。

## 4. 起動、復旧、停止

通常起動はサーバーフォルダーで次を実行します。

```powershell
Set-Location C:\MinecraftServer\fabric-1.21.4
java -Xms2G -Xmx6G -jar .\fabric-server-launch.jar nogui
```

メモリ値は同時利用者数と PC の空きメモリに合わせて調整します。開始後は OP が `/event join`、`/event start shared-survival-reunion` を使います。詳細な少人数テストは [GAME-001 Fabric 実機プレイテスト手順書](game-001-playtest.md) を参照してください。

共有在庫・体力・グループ・タイマーのチェックポイントは、既定ワールドの場合に次へ保存されます。

```text
C:\MinecraftServer\fabric-1.21.4\world\minecraft_suifu_event\game-001-checkpoint.dat
```

別の `level-name` を設定した場合は、`world` の部分がそのワールド名に変わります。サーバーを停止・クラッシュから再起動した直後は自動で試合を進めず、`RECOVERING` になります。OP が `/event status` で確認した後、`/event resume` を実行して残り時間のまま再開します。停止中の実時間は 90 分に含めません。

通常停止は、サーバーコンソールで必ず次を実行し、終了ログを確認します。

```text
stop
```

ウィンドウを閉じる・強制終了する方法は、チェックポイント保存中の破損リスクがあるため通常運用に使いません。チェックポイントが `CORRUPTED` と表示されたときは、自動で新規試合を開始せず、バックアップを保全してログとともに調査します。

## 5. バックアップと次ラウンド

試合前、試合終了後、MOD 更新前には、サーバーを `stop` で完全停止してから、少なくとも次を日時付きフォルダーまたは外部ディスクへコピーします。

```text
world\
world\minecraft_suifu_event\game-001-checkpoint.dat
mods\fabric-platform-0.1.0-SNAPSHOT.jar
server.properties
```

同じワールドで第 2 戦・第 3 戦を行う設計です。終了済み (`FINISHED`) を確認してから OP が `/event reset` を実行すると、チェックポイントと前試合の揮発状態を消去して次のロビーへ戻れます。全員が改めて `/event join` して次試合を準備します。障害調査のため、`/event reset` の前にはバックアップを取ります。

## 6. 導入確認チェックリスト

- [ ] `C:\MinecraftServer\1.21.4` を編集していない。
- [ ] Java 21、Minecraft 1.21.4、Fabric Loader 0.19.3 を使用している。
- [ ] `mods` には Fabric API と GAME-001 の通常 JAR だけを配置した。
- [ ] 配布 JAR 内に 2 つの nested JAR があることを確認した。
- [ ] EULA は運用者本人が確認してから同意した。
- [ ] `pvp=true`、`white-list=true`、`enforce-whitelist=true`、`online-mode=true` を確認した。
- [ ] 管理者を OP、参加者をホワイトリストへ追加した。
- [ ] `stop`、再起動、`/event status`、`/event resume` の復旧手順を少人数で確認した。
- [ ] 参加者へ不要な CurseForge ZIP を配布していない。
