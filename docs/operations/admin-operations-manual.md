# GAME-001 管理者運用マニュアル

最終更新: 2026-07-26

この文書は、GAME-001「共有サバイバル合流ゲーム」の**管理者が実際にサーバーを起動し、試合を運営し、停止・復旧・次ラウンドへ進めるための統合手順**です。通常のMinecraft管理コマンドと、GAME-001固有の`/event`コマンドをここへ集約しています。

> 最優先: 既存Paperサーバー `C:\MinecraftServer\1.21.4` は変更禁止です。このMODはFabric専用であり、Paperへ導入・コピー・起動してはいけません。
>
> コピー方法: 実行用コマンドはすべてコピーしやすいコードブロックでも掲載します。
> **1つのコードブロックには1コマンドだけ**記載しています。`<名前>`等を実際の値へ置き換えてから実行してください。

## 1. 運用対象と前提

| 用途 | 場所 | 使い方 | 注意 |
|---|---|---|---|
| 既存Paper環境 | `C:\MinecraftServer\1.21.4` | 既存用途のまま | **GAME-001では変更しない** |
| Fabric開発サーバー | リポジトリ内 `modules\fabric-platform\run` | `runServer`で起動する検証環境 | テスト用ワールド。配布・本番には使わない |
| Fabric本番サーバー | `C:\MinecraftServer\fabric-1.21.4` | FabricサーバーJARを直接起動 | Paperとは独立したワールド・設定・MODを持つ |

固定する組合せは、Minecraft Java Edition **1.21.4**、Java **21**、Fabric Loader **0.19.3**、Fabric API **0.119.4+1.21.4**、GAME-001配布JARです。参加者は通常のJava 1.21.4クライアントで接続できます。今回のMODはサーバー専用のため、参加者にFabricやCurseForgeのMOD ZIPを配布する必要はありません。

EULAは運用者本人が確認して同意します。開発サーバーは運用者同意済みです。本番を新設する場合は、初回起動で生成された`eula.txt`を本人が読み、同意する場合だけ`eula=true`にします。Javaは次で21系であることを確認します。

```powershell
java -version
```

本番の`mods`には、次の2ファイルだけを置きます。`event-core`と`shared-survival-reunion`はGAME-001 JARへ内包されるため、別JARとして置きません。

```text
fabric-api-0.119.4+1.21.4.jar
fabric-platform-0.1.0-SNAPSHOT.jar
```

導入、MOD更新、`server.properties`の変更は、必ずサーバーを正常停止してから行います。

## 2. 起動・接続・正常停止

### 開発サーバー

開発サーバーは、MODをビルドしてリポジトリ内のテスト用ワールドで起動するための環境です。本番Fabricサーバーや既存Paperサーバーを変更しません。

**毎回必要なのは、サーバーを起動するときの`runServer`だけです。** すでにサーバーが起動中なら、同じコマンドをもう一度実行しません。

> 先に確認: Paperサーバーが起動中なら、Paperコンソールで`stop`を実行して停止する。Paperと開発Fabricサーバーは、どちらも通常25565番ポートを使うため同時に起動できません。

#### 最短の起動手順

`S:`がすでに作成済みなら、次だけ実行する。

```powershell
Set-Location S:\
```

```powershell
.\gradlew.bat --no-problems-report :fabric-platform:runServer
```

`Done`が表示されたら、Minecraft Java 1.21.4から`localhost:25565`へ接続する。

#### `S:`がない場合・PC再起動後・Gradleが日本語パスで失敗する場合

次を**そのPCのログイン後に一度だけ**実行して、リポジトリを短い一時ドライブ`S:`として見せる。ファイルのコピー・移動は行わない。

```powershell
subst S: "C:\Users\yotty\OneDrive\ドキュメント\マイクラのライトマチカ\minecraft_suifu_event"
```

続けて「最短の起動手順」を実行する。

`subst S:`はPCを再起動すると消える。手動で消す必要はなく、消したい場合だけ次を実行する。

```powershell
subst S: /D
```

#### 停止

開発サーバーを起動している画面で、次を入力する。PowerShellのウィンドウを閉じて停止しない。

```text
stop
```

起動完了後、同じPCからMinecraft Java 1.21.4で`localhost:25565`へ接続する。この開発環境では、接続確認時にポート25565、Fabric Loader、Fabric API、GAME-001 MODのロードを確認済みです。実行時の稼働状態はサーバーコンソールで確認する。管理者アカウント`TonTon_1234`はホワイトリスト・OP登録済み。

#### 開発時の最小確認

1. 開発サーバーへ接続する。
2. OPで`/event status`を実行し、`EMPTY`または想定した状態であることを確認する。
3. 今回のボーダー機能を試す場合は、スペクテイターで陸地へ移動してから次を実行する。

```text
/event admin border here 1000
```

### 本番Fabricサーバー

本番フォルダーで起動します。Paperフォルダーへ移動して実行しないでください。

```powershell
Set-Location C:\MinecraftServer\fabric-1.21.4
```

```powershell
java -Xms2G -Xmx6G -jar .\fabric-server-launch.jar nogui
```

`-Xms2G`と`-Xmx6G`は例です。PCの物理メモリと他のアプリの使用量を見て調整します。外部公開のアドレスやトンネル設定は、このサーバーのものだけを使います。ローカル接続先は通常`localhost:25565`です。

### 外部公開方式の選定

楽天ひかりのIPv6（クロスパス）はIPoE/IPv4 over IPv6（DS-Lite）方式です。この環境では、
自宅ルーター内のIPv4ポート転送だけを設定しても、ISP側の共有IPv4を越えて外部から到達できるとは
限りません。そのため、**GAME-001ではUPnPCJを使わず、疎通確認済みのplayit.ggを標準経路**とします。
ルーター設定やWindowsファイアウォールへ、playit用としてTCP 25565の受信開放を追加しません。

| 方式 | 採否 | 参加者側の準備 | 運用判断 |
|---|---|---|---|
| playit.gg | **標準** | Minecraftだけ | DS-Liteでも利用でき、参加者へ自宅IPを知らせずに公開できる。中継遅延と外部サービス依存は受け入れる。 |
| UPnPCJ／手動ポート転送 | 不採用 | Minecraftだけ | UPnPが操作するのは自宅ルーターのNATであり、現在のDS-Lite環境では上流側の制約を解決できない。playitと併用しない。 |
| Tailscale | 少人数の代替 | 全員がTailscaleを導入・ログイン | 公開インターネットへポートを出さず招待者だけ接続できる。固定した少人数には有効だが、10〜20人への導入案内が増える。 |
| 有料Minecraftホスティング／VPS | 将来の本番候補 | Minecraftだけ | 自宅PC・回線への依存を減らせる。費用、Fabric MOD導入、バックアップ、保守方法を別途決める。 |
| 固定グローバルIPv4 | 現状見送り | Minecraftだけ | 直接接続できる可能性があるが、契約・ルーター構成・費用の確認が必要。イベント直前に回線方式を変更しない。 |

根拠資料:

- [楽天ひかり IPv4 over IPv6（DS-Lite）の案内](https://network.mobile.rakuten.co.jp/hikari/information/2020/0417_01/)
- [playit.gg公式: ポート開放不要のゲームサーバー公開](https://playit.gg/docs)
- [Microsoft: UPnPによるNATポートマッピング](https://learn.microsoft.com/en-us/windows/win32/api/natupnp/nn-natupnp-istaticportmapping)
- [Microsoft: Windowsファイアウォールで固定ポートを開くリスク](https://support.microsoft.com/ja-jp/windows/security/firewall/risks-of-allowing-apps-through-windows-firewall)
- [Tailscale: 招待相手への端末共有](https://tailscale.com/docs/features/sharing)

### playit.ggでフレンドを招待する

2026-07-26時点の確認済み構成は次のとおりです。公開アドレスはトンネルを作り直すと変わる
可能性があるため、**フレンドへ送る直前にplayit管理画面を正本として再確認**します。

| 項目 | 現在の設定 |
|---|---|
| Windowsサービス | `playitd` |
| Agent名 | `tonton_minecraft` |
| Tunnel名 | `tonton_tunnel` |
| 種別 | Minecraft Java / Free Network |
| Origin | `127.0.0.1:25565` |
| Proxy Protocol | None |
| 確認済み公開アドレス | `answer-traditional.gl.joinmc.link` |

外部参加を受け付ける手順:

1. PaperサーバーとFabricサーバーが両方停止していることを確認する。同じTCP 25565を使うため、
   **PaperとFabricを同時起動しない**。
2. 今回使うFabricサーバーだけを起動し、コンソールの`Done (...)!`を確認する。
3. 管理者PowerShellで`Get-Service playitd`を実行する。`Stopped`なら`Start-Service playitd`で
   起動し、もう一度状態を確認する。現在のサービス起動種類は`Manual`なので、PC再起動後は毎回確認する。
4. playit管理画面でAgentとTunnelがオンライン、Originが`127.0.0.1:25565`であることを確認する。
5. サーバーコンソールで`whitelist add <Minecraftユーザー名>`を参加者ごとに実行し、
   `whitelist list`で綴りと登録人数を確認する。参加者へOPを与えない。
6. 確認した公開アドレスだけを参加者へ送る。参加者はMinecraft Java Edition 1.21.4の
   「サーバーを追加」または「ダイレクト接続」へ入力する。参加者側のplayit導入は不要。
7. 全員の接続後、`/event admin add all`、`/event admin lobby`、
   `/event start shared-survival-reunion`の順に実行する。

```text
/event admin add all
```

```text
/event admin lobby
```

```text
/event start shared-survival-reunion
```

ホスト側の確認コマンド:

Playitサービスを起動:

```powershell
Start-Service playitd
```

Playitサービスの状態を確認:

```powershell
Get-Service playitd
```

Minecraftサーバーの待受を確認:

```powershell
Get-NetTCPConnection -LocalPort 25565 -State Listen
```

公開アドレスの名前解決を確認:

```powershell
Resolve-DnsName answer-traditional.gl.joinmc.link
```

`playitd=Running`だけではMinecraftサーバー起動の証明になりません。TCP 25565の待受、
Fabricコンソールの`Done`、playit管理画面のオンライン表示をすべて確認します。終了時はFabric
コンソールで`stop`し、公開アドレスをSNS等へ掲載しません。playit Agentが起動したままでも、
Originで待ち受けるMinecraftサーバーが停止していればゲームへは接続できません。

短期の2人接続試験には開発サーバーとplayitを使用できます。ただし、開発サーバーのワールドは
リポジトリ内の検証データです。10〜20人の本番企画では、OneDrive外の
`C:\MinecraftServer\fabric-1.21.4`へ本番環境を作成してから、同じplayitトンネルのOriginを
本番サーバーへ向けます。

### 停止

通常停止は**サーバーコンソール**へ次を入力します。

```text
stop
```

`stop`後は保存完了・終了ログが出てJavaプロセスが終わるまで待ちます。ウィンドウを閉じる、タスクマネージャーで終了する、PCを再起動する方法は、チェックポイントやワールド破損の原因になるため通常運用では禁止です。特に試合中は`stop`で最終チェックポイントを保存します。

Minecraftサーバー停止後、Playitも終了する場合だけ管理者PowerShellで次を実行します。

```powershell
Stop-Service playitd
```

## 3. 日常のMinecraft管理コマンド

以下はMinecraft Java 1.21.4の通常サーバー管理で使う基本コマンドです。コンソールでは先頭の`/`を付けても付けなくても使えます。ゲーム内ではOP権限が必要です。`<...>`は実値へ置換し、`[...]`は省略可能な部分です。

| コマンド | 例 | 影響・注意 |
|---|---|---|
| `/list` | `/list` | 接続中の人数・名前を確認。安全。 |
| `/whitelist list` | `/whitelist list` | ホワイトリスト確認。安全。 |
| `/whitelist add <名前>` | `/whitelist add TonTon_1234` | 参加許可を追加。対象のスペルを確認。 |
| `/whitelist remove <名前>` | `/whitelist remove PlayerA` | 次回以降の接続を拒否。誤操作に注意。 |
| `/whitelist on` / `/whitelist off` | `/whitelist on` | 通常は`on`を維持。`off`は誰でも接続できるため緊急時以外使わない。 |
| `/whitelist reload` | `/whitelist reload` | ファイルを手編集した場合だけ再読込。通常は`add/remove`を使う。 |
| `/op <名前>` | `/op TonTon_1234` | 管理権限を付与。必要最小限の人だけに付与。 |
| `/deop <名前>` | `/deop PlayerA` | 管理権限を外す。誤って自分を外さない。 |
| `/kick <名前> [理由]` | `/kick PlayerA 接続をやり直してください` | 即時切断。試合中に行うと当人は未接続状態になる。 |
| `/ban <名前> [理由]` | `/ban PlayerA ルール違反` | 永続的に接続禁止。運営判断と記録を伴う高影響操作。 |
| `/pardon <名前>` | `/pardon PlayerA` | 名前BANを解除。対象を確認。 |
| `/ban-ip <対象> [理由]` / `/pardon-ip <IP>` | `/ban-ip 203.0.113.10` | 同一回線の別参加者も巻き込む可能性があるため慎重に使う。 |
| `/save-all [flush]` | `/save-all flush` | ワールドを即時保存。開始前バックアップ前や障害対応前に有用。通常は安全だが処理負荷がある。 |
| `/save-on` / `/save-off` | `/save-on` | 通常は`save-on`を維持。`save-off`はクラッシュ時の損失範囲を増やすため、短時間の保守以外で使わない。 |
| `/gamemode <モード> [対象]` | `/gamemode spectator TonTon_1234` | 対象のモードを変更。試合中の参加者へ使うと公平性へ影響。管理者の観察用途だけに限定。 |
| `/tp <対象> <座標>` | `/tp TonTon_1234 0 80 0` | 即時移動。落下・危険地形・イベント参加者の位置を確認して使う。 |
| `/tp <対象> <移動先>` | `/tp TonTon_1234 PlayerA` | 観察用。管理者が参加者へTPすることは許可されている。 |
| `/give <対象> <アイテム> [個数]` | `/give TonTon_1234 minecraft:steak 64` | アイテムを生成する高影響操作。**試合中は原則禁止**。テスト・救済時は参加者へ公平に扱い、記録する。 |
| `/clear <対象> [アイテム] [最大数]` | `/clear PlayerA` | 対象のインベントリを消す高影響操作。**試合中は禁止**。共有在庫の整合性にも影響する。 |
| `/kill <対象>` | `/kill PlayerA` | 対象を死亡させる高影響操作。GAME-001ではグループ死亡を誘発するため、試合中は救済目的を含め原則使わない。 |
| `/say <メッセージ>` | `/say 5分後に試合を開始します` | サーバー全体へ案内を送る。安全だが、進行案内以外へ乱用しない。 |
| `/title <対象> title <文>` | `/title @a title {\"text\":\"試合開始\"}` | 画面中央の案内。試合を止めないが視界を妨げうるため、開始・終了など必要時だけにする。 |
| `/gamerule <規則> [値]` | `/gamerule keepInventory true` | ワールド全体へ影響。GAME-001開始時はMODが`keepInventory=true`にするため、試合中に変更しない。 |
| `/difficulty <難易度>` | `/difficulty normal` | ワールド全体の難易度。試合前に決め、試合中は変えない。 |
| `/time set <day|noon|night|midnight>` | `/time set day` | ワールド時間を変える。試合条件が変わるため、試合中は緊急時以外使わない。 |
| `/time query daytime` | `/time query daytime` | 時刻確認。安全。 |
| `/weather <clear|rain|thunder> [秒]` | `/weather clear 6000` | 天候を変える。試合条件に影響するため、開始前に設定する。 |
| `/worldborder get` | `/worldborder get` | 現在のワールドボーダー確認。安全。 |
| `/worldborder set <距離>` | `/worldborder set 1000` | GAME-001の開始範囲に直接影響。**RUNNING中は手動変更禁止**。 |
| `/worldborder center <X> <Z>` | `/worldborder center 0 0` | 同上。試合中の変更は禁止。 |
| `/setblock <座標> <ブロック>` | `/setblock 0 80 0 minecraft:stone` | ワールドを直接改変する高影響操作。試合中は禁止。検証ワールドの準備にだけ使う。 |
| `/fill <開始座標> <終了座標> <ブロック>` | `/fill 0 70 0 10 70 10 minecraft:stone` | 広範囲のワールドを直接改変する高影響操作。試合中は禁止。実行前に対象座標を二重確認する。 |
| `/reload` | `/reload` | データパックを再読込する。MOD更新には使えず、試合中のルール・負荷へ影響しうるため、通常は停止中の保守でのみ行う。 |
| `/defaultgamemode <モード>` | `/defaultgamemode survival` | 新規参加者の既定モードを変える高影響操作。通常は変更しない。 |

### 通常管理コマンドのコピー用一覧

ゲーム内チャットへ貼り付ける形式で`/`を付けています。サーバーコンソールでもそのまま使えます。
対象名、理由、座標、個数は実際の値へ置き換えてください。

接続者一覧:

```text
/list
```

ホワイトリスト一覧:

```text
/whitelist list
```

ホワイトリストへ追加:

```text
/whitelist add <Minecraftユーザー名>
```

ホワイトリストから削除:

```text
/whitelist remove <Minecraftユーザー名>
```

ホワイトリストを有効化:

```text
/whitelist on
```

ホワイトリストを無効化（通常使用禁止）:

```text
/whitelist off
```

ホワイトリストを再読込:

```text
/whitelist reload
```

OPを付与:

```text
/op <Minecraftユーザー名>
```

OPを解除:

```text
/deop <Minecraftユーザー名>
```

プレイヤーを切断:

```text
/kick <Minecraftユーザー名> <理由>
```

プレイヤーをBAN:

```text
/ban <Minecraftユーザー名> <理由>
```

プレイヤーBANを解除:

```text
/pardon <Minecraftユーザー名>
```

IPアドレスをBAN:

```text
/ban-ip <IPアドレス> <理由>
```

IPアドレスのBANを解除:

```text
/pardon-ip <IPアドレス>
```

ワールドを即時保存:

```text
/save-all flush
```

自動保存を有効化:

```text
/save-on
```

自動保存を無効化（通常使用禁止）:

```text
/save-off
```

ゲームモードを変更:

```text
/gamemode spectator <Minecraftユーザー名>
```

指定座標へTP:

```text
/tp <Minecraftユーザー名> <X> <Y> <Z>
```

別プレイヤーへTP:

```text
/tp <Minecraftユーザー名> <移動先ユーザー名>
```

アイテムを付与（試合中は原則禁止）:

```text
/give <Minecraftユーザー名> <アイテムID> <個数>
```

インベントリを消去（試合中は禁止）:

```text
/clear <Minecraftユーザー名>
```

プレイヤーを死亡させる（試合中は原則禁止）:

```text
/kill <Minecraftユーザー名>
```

全体メッセージ:

```text
/say <メッセージ>
```

画面中央へタイトル表示:

```text
/title @a title {"text":"<メッセージ>"}
```

keepInventoryを有効化（通常はMODへ任せる）:

```text
/gamerule keepInventory true
```

難易度を設定:

```text
/difficulty normal
```

時刻を昼へ設定:

```text
/time set day
```

現在時刻を確認:

```text
/time query daytime
```

天候を晴れへ設定:

```text
/weather clear 6000
```

WorldBorderを確認:

```text
/worldborder get
```

WorldBorderの直径を設定（RUNNING中は禁止）:

```text
/worldborder set 1000
```

WorldBorderの中心を設定（RUNNING中は禁止）:

```text
/worldborder center <X> <Z>
```

1ブロック設置（試合中は禁止）:

```text
/setblock <X> <Y> <Z> <ブロックID>
```

範囲をブロックで埋める（試合中は禁止）:

```text
/fill <開始X> <開始Y> <開始Z> <終了X> <終了Y> <終了Z> <ブロックID>
```

データパックを再読込（通常は試合中に使わない）:

```text
/reload
```

既定ゲームモードを設定:

```text
/defaultgamemode survival
```

管理者`TonTon_1234`は、試合中でも観察・救済のため自分のゲームモード変更とTPを行えます。ただし、管理者もゲーム参加者として`/event join`した場合、通常36枠の在庫はグループ共有の対象です。`/give`やクリエイティブでのアイテム生成は、試合の公平性を壊すため原則禁止です。

## 4. GAME-001の状態と`/event`コマンド

`/event`はGAME-001専用です。実行結果がエラーなら、試合状態を変えずに拒否する設計です。OPとは権限レベル2以上の管理者を指します。

| コマンド | 実行者 | 正常な結果 | 主な拒否・失敗条件 |
|---|---|---|---|
| `/event join` | プレイヤー本人 | `WAITING`ロビーへUUIDで登録。人数を表示。 | 開始要求後・ロビーLOCKED、既に登録済み、コンソール実行。 |
| `/event leave` | プレイヤー本人 | `WAITING`ロビーから退出。 | 未登録、開始要求後・LOCKED、コンソール実行。 |
| `/event lobby status` | 誰でも | `GAME-001ロビー: WAITING / 参加者 N人`等を表示。 | ロビー未初期化。 |
| `/event admin lobby` | OP | ロビー状態と参加者名・UUID一覧を表示。 | ロビー未初期化。参加者0人は「参加者はいません」。 |
| `/event admin add <player>` | OP/コンソール | 現在オンラインの対象を`WAITING`ロビーへ追加し、対象名と人数を表示。 | 既登録、LOCKED、対象がオフライン・不在。 |
| `/event admin add all` | OP/コンソール | 現在オンラインの全員を一括追加し、追加・既登録・失敗人数を表示。 | LOCKEDでは追加前に全体を拒否し、部分追加しない。`all`は予約語。 |
| `/event start shared-survival-reunion` | OP | 参加者全員の接続・安全地点・初期保存を確認後にロビーLOCKED、試合を`RUNNING`へ開始。 | 1人/20人超、開始済み、未接続者、安全地点不足、初期保存・有効化失敗。失敗時は安全側でロビーへ戻るか`RECOVERING`を案内。 |
| `/event status` | OP | `EMPTY`、`RECOVERING`、`RUNNING`、`FINISHED`、`CORRUPTED`と、ある場合は残り時間・エラーを表示。 | 復旧ランタイム未初期化。 |
| `/event admin groups` | OP | 有効な試合のグループ構成を管理者だけに表示。 | 正本未有効化。`RECOVERING`では`/event resume`後に確認する。`FINISHED`では利用しない。 |
| `/event resume` | OP | `RECOVERING`を保存済みの残り時間で`RUNNING`へ戻す。未接続者がいても実行可。 | `EMPTY`、`CORRUPTED`、`FINISHED`、既に`RUNNING`、復元有効化失敗。 |
| `/event escape` | プレイヤー本人 | 実行者を中心に同組全員が同一ディメンション・半径5ブロック以内なら脱出。組全員をスペクテイターへ変更し、順位を記録。 | 進行中の試合なし、グループ外、同組の未接続者、異なるディメンション、距離超過、既に脱出済み。 |
| `/event reset` | OP | `FINISHED`チェックポイントを削除し、次試合用の空`WAITING`ロビーへ戻す。 | `FINISHED`以外、チェックポイント削除失敗、完了ライフサイクル未初期化。 |

### GAME-001コマンドのコピー用一覧

本人をロビーへ登録:

```text
/event join
```

本人をロビーから退出:

```text
/event leave
```

ロビー状態を確認:

```text
/event lobby status
```

管理者がロビー参加者一覧を確認:

```text
/event admin lobby
```

管理者がオンラインの指定プレイヤーを追加:

```text
/event admin add <Minecraftユーザー名>
```

管理者がオンラインプレイヤー全員を追加:

```text
/event admin add all
```

試合を開始:

```text
/event start shared-survival-reunion
```

試合・復旧状態を確認:

```text
/event status
```

管理者が全グループを確認:

```text
/event admin groups
```

保存済み試合を再開:

```text
/event resume
```

合流済みグループを脱出:

```text
/event escape
```

終了済み試合をリセット:

```text
/event reset
```

開始時の自動処理は次のとおりです。

- 2〜20人を2人組・3人組へ編成し、1人組を作らない。
- 1000×1000のWorldBorder内に参加者を分散配置する。
- 通常36枠、装備、オフハンドを空にし、**共有在庫のホットバー1番へステーキ64個**を設定する。
- `keepInventory=true`をワールドへ設定する。これは参加者以外にも影響する。
- 非OP参加者をサバイバルへ変更する。OPのゲームモードと権限には追加制約をかけない。
- 通常36枠と現在体力だけをグループで共有する。装備・オフハンド、空腹度、経験値、ポーション等は共有しない。
- PvPは同グループを含め有効。1人の死亡が確定すると同組全員が死亡し、オーバーワールドの別々の安全地点へ再配置される。アイテムは落とさない。

## 5. 試合当日のタイムライン

### 開始前

1. Fabricサーバーを起動し、`/list`、`/event status`を実行する。新規なら`EMPTY`が正常です。
2. `whitelist`で参加者を確認し、必要な管理者だけを`op`にする。
3. `pvp=true`、`white-list=true`、`enforce-whitelist=true`、`online-mode=true`を本番の`server.properties`で確認する。変更が必要なら停止中に行い、再起動する。
4. 全参加者が接続して本人が`/event join`を実行する。本人操作が難しい場合、管理者は`/event admin add <player>`、または`/event admin add all`で現在オンラインの者を登録できる。
5. 管理者が`/event admin lobby`を実行し、2〜20人、全員の名前・人数を確認する。2人なら2人組、10人なら3人・3人・2人・2人となる。
6. 念のため`/save-all flush`を実行し、試合前バックアップを作る。
7. 海上などを避けたい場合は、OPがスペクテイターで希望の陸地まで探索し、そこで次を実行する。`1000`は辺長であり、16～5,999,984の範囲で指定できる。

```text
/event admin border here 1000
```

   現在地を中心とする正方形が、次試合のWorldBorderと安全スポーン探索範囲になる。開始後・復旧中には変更できない。

### 開始から進行中

1. OPが`/event start shared-survival-reunion`を一度だけ実行する。
2. 成功後、`/event status`が`RUNNING`であり、残り90分前後と表示されることを確認する。
3. 管理者は`/event admin groups`で全グループを確認する。参加者本人には自分のグループ人数が通知される。
4. 試合中はWorldBorder、難易度、時刻、天候、`keepInventory`、参加者のゲームモードを手動変更しない。
5. 各組は合流後、メンバーの一人が`/event escape`を実行する。成功した組はスペクテイターになり、全組脱出または90分経過で試合は`FINISHED`になる。

### 終了・第2戦・第3戦

1. `FINISHED`を`/event status`で確認する。終了済み参加者はスペクテイターです。
2. 次戦前に、サーバーを`stop`で停止したうえで、ワールドとチェックポイントをバックアップする。
3. サーバーを起動し、OPが`/event reset`を実行する。成功すると前試合のチェックポイントと揮発状態が消え、空ロビーへ戻ります。
4. 全員が再度`/event join`し、ロビー確認から開始する。前試合の通常在庫・装備・オフハンドは持ち越しません。同じワールドで第2戦・第3戦を行えます。

## 6. 停止・クラッシュ後の復旧

共有在庫、共有体力、グループ、死亡待ち、残り時間、脱出順位は、既定ワールドでは次のチェックポイントへ保存されます。`level-name`を変えた場合は`world`の部分がその名前になります。

```text
C:\MinecraftServer\fabric-1.21.4\world\minecraft_suifu_event\game-001-checkpoint.dat
```

開発サーバーでは対応する`modules\fabric-platform\run\world\minecraft_suifu_event\game-001-checkpoint.dat`です。原子的保存は主ファイルとバックアップ、世代番号・SHA-256検証を使います。

| `/event status` | 意味 | 管理者の対応 |
|---|---|---|
| `EMPTY` | 保存済み試合がない。 | ロビー受付から新規試合を準備する。 |
| `RUNNING` | 試合進行中。 | 通常運営。必要なら`/event admin groups`で確認する。 |
| `RECOVERING` | 再起動後の復旧待機。タイマーは停止中。 | `/event status`で残り時間を確認し、管理者判断で`/event resume`を一度だけ実行する。全員が再接続していなくてもよい。停止中の時間は90分に含めない。 |
| `FINISHED` | 試合終了済み。再起動後も終了状態を維持。 | 結果・ログ・バックアップを保全してから`/event reset`で次戦へ進む。`/event resume`は使わない。 |
| `CORRUPTED` | チェックポイントが読めない、または整合性を確認できない。 | 新規試合を始めず、`stop`してワールド・チェックポイント・ログを別場所へコピーする。手動削除や上書きをせず、原因調査後に復元方針を決める。 |

正常停止でもクラッシュでも、再起動直後にMODが勝手に試合を再開することはありません。`RECOVERING`からの`/event resume`が唯一の再開操作です。未接続者は所属を維持し、接続時に共有状態が復元されます。

**チェックポイントを手動で削除・編集・別試合へコピーしてはいけません。** `FINISHED`の通常リセットは必ず`/event reset`を使います。`CORRUPTED`時も、先に元ファイルとログを保全します。

## 7. バックアップと復元の運用

バックアップは、少なくとも「試合前」「試合終了後」「MOD更新前」「異常発生直後」に行います。サーバーを`stop`で完全停止してから、日時入りの別フォルダーまたは外部ディスクへコピーします。

```text
world\
world\minecraft_suifu_event\game-001-checkpoint.dat
mods\fabric-platform-0.1.0-SNAPSHOT.jar
server.properties
logs\latest.log
```

復元作業は、対象サーバーを停止し、現在の`world`と`mods`をまず退避してから、**同一Minecraft/Fabric/MOD版**のバックアップを戻します。復元後は起動して`/event status`を確認します。`RECOVERING`なら運営判断で`/event resume`、`FINISHED`なら結果を確認してから`/event reset`です。互換性未確認のMOD版へチェックポイントだけを移さないでください。

## 8. ワールド再生成

新しい地形で試合を始める場合は、**Fabric本番環境**だけを対象にする。既存Paper環境
`C:\MinecraftServer\1.21.4`は変更しない。現在のワールドとチェックポイントを削除せず退避すれば、いつでも元に戻せる。

1. Fabricサーバーのコンソールで`stop`を実行し、完全停止を確認する。
2. `C:\MinecraftServer\fabric-1.21.4`を開く。
3. `world`フォルダーを、例えば`world_2026-07-28_old`へ**名前変更**する。削除しない。
4. Fabricサーバーを通常どおり起動する。新しい`world`と新しいGAME-001チェックポイント保存先が生成される。
5. 起動後、OPはスペクテイターで陸地を探し、開始前に`/event admin border here 1000`を実行して試合範囲を決める。

元のワールドへ戻す場合は、Fabricサーバー停止後に新しい`world`を別名へ退避し、元のフォルダー名を`world`へ戻してから起動する。

## 9. トラブルシュート

| 症状 | 確認・対応 |
|---|---|
| `localhost:25565`へ接続できない | サーバーコンソールに起動完了が出ているか、同じPCなら接続先を`localhost:25565`にしているか確認。別PCなら本番サーバーの公開方法・ファイアウォール・トンネルを確認する。既存Paperと同じ25565を同時起動しない。 |
| フレンドだけが公開アドレスへ接続できない | Fabricコンソールの`Done`、TCP 25565の待受、`playitd=Running`、playit管理画面のAgent/Tunnelオンライン、Origin、最新公開アドレス、`whitelist list`を順に確認する。UPnPCJやルーターの受信開放を追加しない。 |
| `Get-Service playitd`が`Stopped`または見つからない | playit Agentを通常の手順で起動する。サービスは現在`Manual`のため、PC再起動後に確認する。再インストールやサービス設定変更は、既存トンネル情報を保全してから別途実施する。 |
| playit経由だけ遅延・タイムアウトがある | 参加者ごとの発生時刻と地域を記録し、playitの遅延テストと障害情報を確認する。サーバーTPS、PC負荷、上り回線も切り分ける。改善しなければ少人数はTailscale、本番は有料ホスティングを検討する。 |
| 公開アドレスが名前解決できない | playit管理画面で最新アドレスを再取得する。古いアドレスを使い続けず、`Resolve-DnsName <最新アドレス>`で確認してから再共有する。 |
| 「古い/新しいクライアント」等の版不一致 | サーバー、参加者ともMinecraft Java 1.21.4を使う。参加者側に今回のFabric MODは不要。 |
| 接続がホワイトリストで拒否される | コンソールで`whitelist list`を確認し、`whitelist add <正確な名前>`を実行する。`TonTon_1234`の綴りも確認する。 |
| OPコマンドが使えない | `op <名前>`後に再接続するか、`/op`実行結果を確認する。OP付与は管理者だけに留める。 |
| MODがロードされない | 本番`mods`にFabric APIと通常のGAME-001 JARがあるか、`-sources.jar`を入れていないか、サーバーログの`Fabric`と`minecraft_suifu_event`行を確認する。配布JARを作り直す場合は`test build`を通す。 |
| `/event start`が人数で拒否される | 全員が接続したうえで各自`/event join`、またはOPが`/event admin add <player\|all>`を実行し、`/event admin lobby`で2〜20人を確認する。1人では開始できない。 |
| `/event start`が安全地点・接続で失敗する | 参加者が全員オンラインか確認し、WorldBorderを試合中以外に手動変更していないか確認する。失敗時はロビーを確認し、原因を解消してから再試行する。 |
| `/event escape`が失敗する | 同じグループ全員がオンラインで、実行者と同一ディメンション、実行者中心の半径5ブロック以内にいることを確認する。 |
| 再起動後に試合が動かない | 正常。`RECOVERING`なら`/event status`を確認してOPが`/event resume`を実行する。 |
| `CORRUPTED`になる | 新規開始・手動削除をせず、`stop`後に`world`、チェックポイント、`logs/latest.log`を退避する。primary/backupのどちらが読めないかを含めて調査する。 |
| 開発サーバーのGradleがパスで失敗する | 「開発サーバー」の`subst S:`手順で短いパスから`runServer`を実行する。 |

最初に見るログは、本番なら`C:\MinecraftServer\fabric-1.21.4\logs\latest.log`、開発なら`modules\fabric-platform\run\logs\latest.log`です。問題報告には、発生時刻、実行したコマンド、`/event status`出力、参加人数、ログの該当部分を残します。

## 10. 当日のチェックリスト

### 開始前

- [ ] Paperの`C:\MinecraftServer\1.21.4`へ触れていない。
- [ ] Java 21、Minecraft 1.21.4、Fabric Loader 0.19.3、Fabric API 0.119.4+1.21.4を確認した。
- [ ] Fabric本番の`mods`にFabric APIと通常GAME-001 JARだけがある。
- [ ] EULAを運用者本人が同意済み。
- [ ] `pvp=true`、ホワイトリスト、`online-mode=true`を確認した。
- [ ] Paperが停止し、FabricだけがTCP 25565で待ち受けている。
- [ ] `playitd=Running`、Agent/Tunnelオンライン、Originと最新公開アドレスを確認した。
- [ ] UPnPCJ、手動ポート転送、不要なWindows受信25565開放を併用していない。
- [ ] 最新のplayit公開アドレスを参加者だけへ共有した。
- [ ] `TonTon_1234`を含む必要な運営者だけがOPである。
- [ ] 試合前の`world`とMOD、設定、ログをバックアップした。
- [ ] `/event status`が想定どおり`EMPTY`または前試合の`FINISHED`である。

### 開始時

- [ ] 参加者全員がJava 1.21.4で接続した。
- [ ] 全員が`/event join`を実行した。
- [ ] `/event admin lobby`で2〜20人・名前・人数を確認した。
- [ ] `/event start shared-survival-reunion`をOPが一度だけ実行した。
- [ ] `/event status`が`RUNNING`、`/event admin groups`が期待する組分けである。
- [ ] 開始アイテム、分散配置、共有体力・共有通常在庫の動作を少人数で確認済みである。

### 終了後

- [ ] `FINISHED`と順位・参加者のスペクテイター化を確認した。
- [ ] `stop`で正常停止し、終了後バックアップを取った。
- [ ] 次戦を行う場合のみ、起動後にOPが`/event reset`を実行した。
- [ ] 問題があれば`latest.log`、時刻、コマンド、`/event status`を保存した。

## 11. 参加者へ事前に伝えるルール

次を参加者へ共有します。

- Java Edition 1.21.4の通常クライアントで指定アドレスへ接続する。今回のGAME-001用Fabric/CurseForge MOD ZIPは不要。
- 入室後は自分で`/event join`を実行し、開始前に`/event lobby status`で登録を確認する。
- 通常インベントリ36枠と現在体力だけが同組で共有される。装備・オフハンド、空腹度、経験値、ポーション効果などは共有されない。
- PvPは有効で、誰か1人が死亡すると同組全員が死亡・再配置される。アイテムはドロップしない。
- ネザー・エンドへ行けるが、脱出には同組全員が同一ディメンションで、実行者から半径5ブロック以内に集まる必要がある。揃ったら一人が`/event escape`を実行する。
- 脱出した組はスペクテイターになる。全組脱出または90分で試合終了。
- 外部通話での位置共有、看板・本・地図・名前等を使った情報共有はしない。これは技術的な制限ではなく、参加者ルールとして守る。
- 切断した場合は再接続する。試合停止後は管理者が`/event resume`するまで進行しない。

## 関連資料

- [Fabricサーバー構築・運用手順](fabric-server-setup.md): 新しい本番Fabric環境の導入手順
- [Fabric実機プレイテスト手順書](game-001-playtest.md): 1人拒否・2人最小開始・10人代表結合試験
- [GAME-001の決定事項](../requirements/game-001-decisions.md): 変更しないゲームルール
- [実装状況](../development/implementation-status.md): 実装範囲と検証結果
