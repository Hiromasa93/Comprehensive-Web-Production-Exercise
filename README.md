# KAWATELIER

KAWATELIERは、初めてレザークラフトをする人が、道具・材料の準備から革パーツの裁断までを学ぶためのWebアプリケーションです。運営者が講座を管理し、受講者が公開された講座を閲覧できます。公開状態に応じた画面表示や、確認画面を経由する登録・編集の流れを実装しています。

- **受講者向け**　トップページ、公開講座一覧、公開講座詳細
- **管理側**　講座一覧、下書き登録、内容の確認・編集、公開・非公開の切り替え、非公開講座の削除
- **現在の制限**　管理者認証と独立した教材管理は後続の実装範囲です。「はじめての方へ」「よくある質問」は準備中です。管理者認証の導入までは `127.0.0.1` で待ち受け、起動したPC内で利用します。

## 使用技術と必要な環境

| 項目 | 現行の設定・用途 |
|---|---|
| Java | JDK 21。`pom.xml` の `java.version` に合わせる |
| Spring Boot | 4.2.0。Spring MVCとThymeleafで画面を構成 |
| MyBatis | Spring Boot Starter 4.1.0。MySQLへのアクセスに使用 |
| Maven | Wrapper 3.3.4がMaven 3.10.1を取得。Maven本体の事前インストールは不要 |
| MySQL | Dockerイメージ `mysql:8.0`。Javaアプリはホスト上で実行 |
| Docker | Docker Desktop、またはDocker EngineとCompose。`docker compose` が使えること |
| Git・ブラウザ | Gitはクローンに使用。推奨環境はWindowsのPowerShellとChrome |

以下はWindows PowerShell向けです。クローン後のコマンドは、このREADMEと `pom.xml` があるプロジェクト直下で実行します。

## ローカル開発の起動手順

### 1. ソースの取得と環境の確認

GitリポジトリのURLは、配布元で案内されたクローン用URLを入力します。すでに展開済みのソースがある場合は、そのフォルダを開いて環境確認から始めてください。

```powershell
$repositoryUrl = Read-Host 'KAWATELIERのクローン用URL'
git clone $repositoryUrl Comprehensive-Web-Production-Exercise
Set-Location Comprehensive-Web-Production-Exercise

git --version
java -version
javac -version
docker version
docker compose version
```

`java` と `javac` がともに21であることを確認します。Docker DesktopまたはDocker Engineを起動し、`docker version` でサーバー側の情報も表示されることを確認してください。

### 2. 初回の設定

```powershell
if (-not (Test-Path -LiteralPath .env)) {
    Copy-Item -LiteralPath .env.example -Destination .env
}
```

初回は `.env` の `TASKAPP_DB_PASSWORD` と `MYSQL_ROOT_PASSWORD` を、それぞれ異なる推測困難な値に置き換えます。ComposeとSpring Bootの両方で同じ内容として解釈されるよう、引用符や空白を付けず、十分に長いランダムな英数字を使用できます。既存環境では、現在のDBの認証情報に合わせてください。`.env` はGit管理対象外です。

- **Docker Compose** は `.env` を変数展開に使用します。`compose.yaml` が `TASKAPP_DB_PASSWORD` をコンテナの `MYSQL_PASSWORD` に、`MYSQL_ROOT_PASSWORD` を同名のコンテナ環境変数に渡します。起動シェルに同名の環境変数がある場合は、そちらがComposeの展開に優先されます。 [Docker Composeの変数展開](https://docs.docker.com/compose/how-tos/environment-variables/variable-interpolation/)
- **Spring Boot** は `spring.config.import=optional:file:./.env[.properties]` により、作業ディレクトリの `.env` をproperties形式として読み込みます。DB接続に使うのは `TASKAPP_DB_PASSWORD` です。プロセスの同名環境変数は、このファイルの値より優先されます。

### 3. MySQLの起動と初期化

```powershell
docker compose up -d mysql
docker compose ps mysql
```

`mysql` が `healthy` になるまで待ちます。初回はイメージの取得とDBの初期化に時間がかかります。状態を調べる場合は `docker compose logs mysql` を使います。

| 接続項目 | 設定 |
|---|---|
| ホスト側 | `127.0.0.1:3307` |
| コンテナ側 | `3306` |
| データベース | `taskapp` |
| アプリ用ユーザー | `taskapp_user` |

空のデータ領域では、MySQLイメージがDBとユーザーを初期化し、`docker/mysql/init/001-create-courses.sql` が空の `courses` テーブルを作成します。講座の初期データは登録されません。データは名前付きボリューム `mysql_data` に保存されます。既存ボリュームがある場合、次回の起動で既存データを再利用します。`.env` や初期化SQLを編集しても、既存ユーザーのパスワードや既存テーブルの定義は変わりません。別のMySQL環境のデータは自動移行されません。

### 4. Javaアプリの起動

同じプロジェクト直下のPowerShellで実行します。

```powershell
.\mvnw.cmd spring-boot:run
```

WrapperはMavenの版を揃えるために使用します。初回はMaven本体や依存ライブラリの取得にインターネット接続が必要です。コンパイルで生成される `target/` は再生成できるためGit管理対象外です。VS Codeから起動する場合も、作業ディレクトリをプロジェクト直下に指定します。 [Apache Maven Wrapper](https://maven.apache.org/tools/wrapper/)

macOS・Linuxでは、JDK 21、Docker Compose、POSIXシェルを準備し、同じディレクトリで `sh ./mvnw spring-boot:run` を使用できます。`mvnw` のGit上の実行権限がない状態に対応した呼び出し方です。実環境での再現は未確認です。

### 5. アクセスと起動確認

起動ログでアプリケーションの起動完了を確認し、以下をブラウザで開きます。

| 画面 | URL |
|---|---|
| 受講者向けトップ | <http://127.0.0.1:8080/> |
| 公開講座一覧 | <http://127.0.0.1:8080/courses> |
| 管理側の講座一覧 | <http://127.0.0.1:8080/admin/courses> |
| 新規講座登録 | <http://127.0.0.1:8080/admin/courses/new> |

新規DBでは、公開講座一覧と管理一覧は空の状態で表示されます。公開済みの講座がある場合は、一覧のリンクから `/courses/{id}` の詳細画面を確認できます。管理一覧では、登録済み講座のリンクから `/admin/courses/{id}/edit` を開けます。

## 設定ファイルの役割

| ファイル | 役割 |
|---|---|
| `src/main/resources/application.properties` | アプリに含まれる既定設定。Mavenビルドでクラスパスに配置 |
| プロジェクト直下の `application.properties` | プロジェクト直下から起動するときに使われる外部設定。現行の設定値はクラスパス側と同じ |

Spring Bootの既定の探索順では、作業ディレクトリ側の外部設定が同名のクラスパス設定を上書きできます。別のディレクトリから起動する場合は、プロジェクト直下の外部設定や `.env` が見つからないことがあります。プロファイル、設定場所の指定、環境変数や起動引数による上書きもあるため、設定変更時は実際の起動方法を確認してください。例として `SERVER_PORT` はWebポート、`SPRING_DATASOURCE_URL` はDBの接続先に対応します。待受アドレスはループバックを維持してください。 [Spring Bootの外部設定](https://docs.spring.io/spring-boot/reference/features/external-config.html)

## 停止とデータの保存

Spring Bootを起動した端末で `Ctrl+C` を押します。その後、プロジェクト直下で `docker compose stop mysql` を実行すると、当該サービスを停止できます。再開は `docker compose up -d mysql` です。コンテナを片付ける場合は `docker compose down` でも名前付きボリュームは維持されます。`docker compose down -v` はボリューム内の講座データを削除するため、通常の停止には使用しません。意図的に初期化する場合は、先にデータのバックアップと復元手順を用意してください。

## トラブルシューティング

| 症状 | 確認すること |
|---|---|
| Javaの版が合わない | `java -version` と `javac -version` を確認。`JAVA_HOME` と `PATH` をJDK 21に揃える |
| MySQLに接続できない | `docker compose ps mysql` で状態を確認。DB名、ホスト側ポート、既存ボリュームの認証情報、Spring Bootの実効設定を照合する |
| パスワード変数が見つからない | 作業ディレクトリ、ファイル名が `.env` であること、必要な変数名を確認。値はログや画面共有に出さない |
| Maven Wrapperが失敗する | `pom.xml` のある場所で実行し、JDK、Wrapper設定ファイル、初回ダウンロード時のネットワーク・プロキシ設定を確認する |
| ポートが使用中 | 下記の手順で利用中のプロセスとコンテナを確認する |

Webサーバーの既定ポートは `8080`、MySQLのホスト側ポートは `3307` です。競合時は、対象を特定してから、自分のアプリの停止や空きポートへの変更を検討します。

```powershell
Get-NetTCPConnection -State Listen -LocalPort 8080,3307 -ErrorAction SilentlyContinue |
    Select-Object LocalAddress, LocalPort, OwningProcess
docker ps --format 'table {{.Names}}\t{{.Ports}}'
```

`OwningProcess` のプロセス名は `Get-Process -Id <PID>` の `<PID>` を実際の値に置き換えて確認します。Webポートを変更した場合はブラウザのURLや手動テストの接続先を揃えます。MySQLのホスト側ポートを変更する場合は、Composeの左側のポートとSpring Bootの実効JDBC URLを揃えます。コンテナ側の `3306` とループバック制限は維持してください。
