# Comprehensive-Web-Production-Exercise

## ローカル開発の起動手順

Java アプリは PC 上で実行し、MySQL 8.0 は Docker Compose で起動します。
Docker Desktop（Docker Engine）を先に起動してください。

### 1. 初回の設定

プロジェクトのルート（この README があるフォルダー）で実行します。
`.env` がすでに存在する場合、コピーは不要です。

```powershell
Copy-Item .env.example .env
```

`.env` の `TASKAPP_DB_PASSWORD` と `MYSQL_ROOT_PASSWORD` に、それぞれ別のパスワードを設定してください。
`.env` は Git の管理対象外です。

### 2. MySQL の起動

```powershell
docker compose up -d
docker compose ps
```

`mysql` が `healthy` になるまで待ちます。初回はイメージの取得と DB の初期化に時間がかかります。
ログは `docker compose logs -f mysql` で確認できます（Ctrl+C でログ表示を終了）。

| 接続項目 | 値 |
| --- | --- |
| ホスト | `127.0.0.1` |
| ポート | `3307` |
| データベース | `taskapp` |
| ユーザー | `taskapp_user` |
| パスワード | `.env` の `TASKAPP_DB_PASSWORD` |

初回起動時に `docker/mysql/init/001-create-courses.sql` から空の `courses` テーブルを作成します。
既存の別の MySQL のデータは自動では移行しません。
ポート `3307` を別のコンテナや MySQL が使用中の場合は、そちらを停止してから起動してください。

この環境では、既存の別プロジェクトの `fw2-mysql` が `3307` を使用していました。
そちらの利用を終えてから `docker stop fw2-mysql` で停止すると、この構成を起動できます。
既存コンテナのデータはこの構成の DB とは別です。既存データが必要な場合は、先にバックアップして移行してください。

### 3. Java アプリの起動

プロジェクトのルートで起動すると、Java アプリも `.env` を読み込みます。
Spring Boot はこのファイルを properties 形式で読むため、`TASKAPP_DB_PASSWORD` は引用符で囲まずに記入してください。
環境変数 `TASKAPP_DB_PASSWORD` が設定されている場合は、その値が優先されます。

```powershell
.\mvnw.cmd spring-boot:run
```

VS Code の「Run Java」でも、プロジェクトのルートを作業ディレクトリにしてください。
JDK は `pom.xml` に合わせて Java 21 を使用します。

管理者認証の導入前は、待受アドレスを `127.0.0.1` に限定し、起動したPC内でのみ利用します。外部公開は想定していません。

- [受講者向けトップページ](http://127.0.0.1:8080/)
- [公開講座一覧](http://127.0.0.1:8080/courses)
- [管理側講座一覧](http://127.0.0.1:8080/admin/courses)

### 停止とデータの保存

```powershell
docker compose down
```

DB データは `mysql_data` ボリュームに残り、次の `docker compose up -d` で再利用されます。
`docker compose down -v` は DB データを削除するため、通常の停止には使用しないでください。

初期化 SQL と `.env` の DB パスワードは、空のデータ領域を初期化するときだけ適用されます。
既存ボリュームがある状態で `.env` を変更しても MySQL 内のパスワードは変更されません。
パスワード変更時は MySQL 内のユーザー設定と Java 側の環境変数も合わせて更新してください。
