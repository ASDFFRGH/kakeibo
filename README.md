# My 家計簿

Androidを中心に、オフラインで記録し、必要なときだけ自宅PCへ同期できる家計簿アプリです。PCではWeb画面から同じ支出・カテゴリを管理できます。

## 構成

- `android/`: Kotlin、Jetpack Compose、Room、Retrofit
- `backend/`: Go REST API、PostgreSQL
- `frontend/`: Next.js、React、TypeScript
- `docker-compose.yml`: PostgreSQL、Backend、Frontendの一括起動

## PCで起動する

必要なものはDocker Desktop（Docker Compose v2対応）のみです。GoやNode.js、PostgreSQLをPCへ直接インストールする必要はありません。

```bash
cp .env.example .env
docker compose up --build
```

初回起動時にDB Migrationと初期カテゴリの登録が自動実行されます。起動後は次のURLを開きます。

- Web画面: http://localhost:3000
- API: http://localhost:8080/api/v1
- ヘルスチェック: http://localhost:8080/health

バックグラウンドで起動する場合:

```bash
docker compose up --build -d
docker compose logs -f
```

アプリやソースコードを更新した後は、古いBackendコンテナを再利用しないよう次のコマンドで更新してください。Dockerイメージを再構築し、家計簿とギャンブルの両同期APIが利用できることまで自動確認します。PostgreSQLのデータは保持されます。

```bash
./scripts/update-local-stack.sh
```

停止する場合:

```bash
docker compose down
```

DBデータも削除して完全に初期化する場合だけ、次を使います。

```bash
docker compose down -v
```

通常の停止ではPostgreSQLのデータはDocker Volumeに保持されます。ポートやDBパスワードは`.env`で変更できます。

## Androidアプリを起動する

Android Studio、JDK 17、Android SDK 35を使用します。Android Studioで`android/`ディレクトリを開き、Gradle Syncを実行してください。

### エミュレータで起動

1. PC側で`docker compose up --build`を実行します。
2. Android StudioのDevice ManagerでAndroid 10（API 29）以上の端末を作成します。
3. `app`構成を選び、Runを実行します。
4. いずれかの台帳のカレンダー右上にある「同期」を押します。家計簿・カテゴリ・ギャンブル・FXを1回で同期できます。

デバッグビルドの接続先は、エミュレータからホストPCを表す次のURLです。

```text
http://10.0.2.2:8080/api/v1/
```

### Android実機で起動

実機とPCを同じWi-Fiへ接続し、PCのLAN内IPアドレスを確認します。macOSでは通常、次で確認できます。

```bash
ipconfig getifaddr en0
```

例としてPCのIPが`192.168.1.20`なら、Android StudioのTerminalから次のようにビルドします。

```bash
cd android
./gradlew installDebug -PAPI_BASE_URL=http://192.168.1.20:8080/api/v1/
```

末尾の`/`は必須です。USBデバッグを有効にした実機を接続してAndroid StudioからRunする場合は、Android StudioのGradle設定へ同じプロパティを渡すか、`android/gradle.properties`へ次を一時的に追記します。

```properties
API_BASE_URL=http://192.168.1.20:8080/api/v1/
```

PCのファイアウォールでTCP `8080`への接続が許可されていることも確認してください。実機からブラウザで`http://PCのIP:8080/health`を開き、`{"data":{"status":"ok"},"success":true}`が表示されれば接続できます。

## Androidのアプリ名とアイコンを変更する

### アプリ名

Androidのアプリ名は`android/app/src/main/res/values/strings.xml`の`app_name`で管理しています。

```xml
<string name="app_name">My 家計簿</string>
```

`AndroidManifest.xml`とアプリ内のタイトルはこの値を参照するため、`app_name`を変更するとランチャー上の名前と画面タイトルが同時に変わります。

### アプリアイコン

現在のアイコンは、深緑の背景に財布とコインを配置したデザインです。関連ファイルは次の通りです。

- `android/app/src/main/res/drawable/ic_launcher_foreground.xml`: アイコン前景
- `android/app/src/main/res/drawable/ic_launcher_legacy.xml`: Android 7.1以前向けアイコン
- `android/app/src/main/res/values/colors.xml`: アイコン背景色
- `android/app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml`: 通常のアダプティブアイコン
- `android/app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml`: 円形のアダプティブアイコン

Android Studioで画像から変更する場合は、`android/app`を右クリックして「New」→「Image Asset」を開きます。「Launcher Icons (Adaptive and Legacy)」を選び、Foreground LayerとBackground Layerを設定して`ic_launcher`という名前で生成してください。既存ファイルを置き換えた後にアプリを再インストールすると反映されます。

## 使い方

Androidでは支出・収入とカテゴリを端末内のRoom Databaseへ保存するため、PCが停止中でも登録・編集・削除できます。いずれかの台帳のカレンダー右上にある「同期」を押したときだけPCのAPIへ接続し、家計簿・カテゴリ・ギャンブル・FXをまとめて同期します。

「ギャンブル」と「FX」には、それぞれ専用のカレンダー、入力画面、集計、ゴミ箱があります。FXは「FX」タブから登録します。これまでの記録も種目が `FX`、`fx`、`ＦＸ` などなら、自動で「FX」に表示されます。前後の空白、全角・半角、大文字・小文字の違いは無視します。「株」「FX関連」など、ほかの種目は「ギャンブル」に残ります。保存済みの記録は書き換えません。

月別の集計では投資額・回収額・収支・件数を確認できます。内訳はギャンブルが種目別、FXが取引日別です。「全期間」ではそれぞれ月別の内訳を表示します。Androidではオフラインでも確認できます。どちらも家計簿の収入・支出・サマリー・グラフには含まれません。

収支一覧の前月・翌月ボタンで表示月を切り替えられます。収入合計、支出合計、差引と件数は選択月だけで集計され、カテゴリでも絞り込めます。金額は収入を緑、支出を赤で表示します。カテゴリは全期間の利用件数が多い順（同数ならカテゴリ名順）に表示され、新規登録では最も利用頻度が高いカテゴリが初期値になります。Androidでカテゴリ絞り込み中の場合は、絞り込み対象のカテゴリを優先します。選択月で「収支を追加」を押すと、その月の日付が入力画面の初期値になります。Androidでの表示、絞り込み、カテゴリ順の算出はRoom内のデータだけで動作するため、オフラインでも利用できます。

Web画面で変更したデータも次回のAndroid同期で端末へ反映されます。同じデータが両方で変更された場合は、`updated_at`が新しいデータを優先し、同時刻ならサーバー側を優先します。削除は同期のため論理削除として保持されます。

### カテゴリ別の予算を管理する（Android）

家計簿カレンダー左上のメニューから「予算管理」を開き、支出カテゴリを選んで毎月の基本予算を入力します。基本予算は過去を含むすべての月に適用されます。特定の月だけ変えたい場合は、左右の矢印で対象月に移動し、カテゴリをタップして「○年○月だけ変更」にチェックを入れます。チェックを外して保存すると、その月も基本予算に戻ります。「予算設定を削除」で基本予算とすべての月の個別設定を削除しても、記録済みの支出は残ります。

カレンダーの予算欄はタップで折りたためます。消費率は70%未満を緑、70%以上90%未満を黄、90%以上100%未満をオレンジ、100%以上を赤で表示します。支出の入力中は登録後の残額を確認できます。事前の通知はなく、予算を超える場合だけ保存前に超過額を表示します。「登録する」を押せばそのまま記録できます。

支出日を基準に月ごとに集計し、残額や超過額は繰り越しません。記録済みの固定費と同期で取り込んだ支出も含みます。削除済みの支出と収入は除きます。設定は端末内の `budgets.db` に保存し、PCや別の端末へは同期しません。

### 毎月の固定費を確認する（Android）

家計簿カレンダー左上のメニューから「固定費」→「追加」を開き、項目名・支出カテゴリ・開始月を選びます。設定を保存しても支出は作成されません。鉛筆アイコンから設定を編集したり、毎月の確認を停止したりできます。

「開始月」の右矢印で翌年1月など、先の月も指定できます。今月の一覧に「開始予定」と表示され、開始月までは記録の確認や入力漏れのお知らせが出ません。開始月を変更しても、すでに記録した支出は残ります。

固定費一覧で項目名を長押しし、名前を確認して「設定を削除」を押すと、その項目の設定と今後のお知らせを削除できます。記録済みの支出と同期状態はそのまま残ります。削除した設定はゴミ箱から復元できません。同じ名前で作り直すと別の項目になり、以前の支出とは紐付きません。

- **固定額**では月額と支払日を設定します。指定日がない月は月末になります。「確認する」でその月の金額と年月日を確認し、「OK（記録する）」を押すと1件の支出になります。
- **毎月変わる**では月額を設定しません。対象月の「金額を入力」から請求額とその月の支払日を指定し、「記録する」を押します。
- 前月分が未入力なら、家計簿を開いたときに確認が表示されます。「あとで」や時間経過で閉じても記録されません。固定費一覧の左右の矢印から、過去の月も確認できます。通知はアプリ内のみです。

設定は端末内の `fixed-costs.db` に保存します。項目IDと対象年月から支出IDを決め、同じ月の重複記録を防ぎます。通常の「収支を追加」で同じ名前の支出を入力しても固定費とは自動で結び付きません。固定費から記録した支出は「記録済み」から編集でき、削除後はゴミ箱から復元できます。後で支出日を編集しても、確認した対象月との対応は変わりません。

手動同期の対象は通常のカテゴリ、確定した家計簿の収支、ギャンブル、FXです。固定費の設定はPCや別の端末には同期されません。既存の `kakeibo.db` のスキーマと同期APIには変更がないため、機能を外す場合も、同じアプリID・署名でバージョン番号を上げた修正版から確定済みの収支を扱えます。アンインストールやデータ消去は不要です。

### 同期を利用できる条件

Androidの「同期」ボタンを使うには、次の条件を満たす必要があります。

- PC側でPostgreSQLとBackend APIが起動し、`http://PCのアドレス:8080/health`が成功する
- Androidアプリのビルド時に、端末から到達できる`API_BASE_URL`が設定されている
- エミュレータでは通常`http://10.0.2.2:8080/api/v1/`を使う
- 実機ではPCと同じWi-Fiへ接続し、`http://PCのLAN内IP:8080/api/v1/`を使う
- PCのファイアウォールやネットワーク設定でTCP 8080への通信が許可されている
- `API_BASE_URL`の末尾に`/`が付いている

同期に失敗した場合、Android画面には通信、HTTP応答、応答データ、端末内データベースなどの原因が表示されます。HTTP 404の場合はPC側のBackendが古い可能性があるため、`./scripts/update-local-stack.sh`を実行してください。より詳しい例外情報は、Logcatでタグ`KakeiboSync`を絞り込むと確認できます。

AndroidとWebの「ゴミ箱」では、論理削除した支出とカテゴリを確認して復元できます。Androidでの復元はオフラインでも利用でき、次回同期時にサーバーへ反映されます。削除済みカテゴリに属する支出を復元した場合は、参照先カテゴリも同時に復元されます。

各台帳のカレンダー左上メニューには「サマリー」（一覧アイコン）と「レポート」（円グラフアイコン）があり、家計簿・ギャンブル・FXで共通して利用できます。家計簿のサマリーはAndroidとWebで「月別」「全期間」を選べ、収入合計、支出合計、差引、収入件数、支出件数を表示します。全期間では月別内訳を新しい月から表示し、月をタップするとその月のサマリーを開きます。サマリーからレポートへ移動した場合も、表示中の月を引き継ぎます。

家計簿のレポートは従来のサマリー画面を引き継ぎ、Androidでは月別・年別のカテゴリ別内訳を表示し、内訳をタップすると明細を確認できます。カテゴリ分析はレポート上部の操作から開けます。Webでは日別・週別（月曜始まり）・月別・年別の時間単位で収支を表示します。Androidはオフラインでも利用できます。

ギャンブルとFXのレポートでは、Androidで月別・年別を切り替え、内訳をタップすると明細を確認できます。ギャンブルは種目別、FXは月別レポートで取引日別、年別レポートで月別に投資額や回収額を表示します。Webでは日別・週別（月曜始まり）・月別・年別を選べ、年別では月ごと、それ以外では日ごとに収支を表示します。

Webの家計簿は`/summary`が概要（サマリー）、`/report`がレポートです。

Androidの各カレンダーでは月間収支を日付の上に表示し、空き週の余白を日付の上へ配置します。

カレンダーの背景色は家計簿が薄い緑、ギャンブルが薄いオレンジ、FXが薄い青です。各カレンダーの右上には「同期」ボタンがあります。Androidではこのボタンで全台帳とカテゴリをまとめて同期し、Webでは家計簿・カテゴリ・ギャンブル・FXをまとめてAPIから再取得します。左上のメニューには「ゴミ箱」と各台帳のレポートまたはサマリーがあります。

「全体サマリー」の「合計に含める」で、家計簿・ギャンブル・FXを個別に選べます。最初は3つとも選択されています。たとえばギャンブルとFXだけの収支を見たいときは、家計簿のチェックを外してください。月別・年別・全期間を切り替えても選択は維持されます。すべて外すと合計は0円になり、各台帳の内訳はそのまま確認できます。

## CI/CD

GitHub Actionsの`CI`ワークフローは、`main`へのpushとPull Requestで次を並列実行します。

- BackendのGoテスト
- Webのテスト、型チェック、フォーマットチェック、本番ビルド
- Androidの単体テスト、lint、Debug APKビルド

`v*`形式のタグをpushすると`Release`ワークフローがAndroid APKを再検証・ビルドし、`my-kakeibo-<タグ>.apk`をGitHub Releasesへ自動公開します。リリース前にBackend側の家計簿・ギャンブル同期経路も検証します。Androidの同期先URLはGitHub ActionsのRepository Variable `ANDROID_API_BASE_URL`、既存APKと同じ署名鍵のBase64値はActions Secret `ANDROID_DEBUG_KEYSTORE_BASE64`で管理し、絶対URLかつ`/api/v1/`で終わる形式だけを許可します。

Androidアプリは起動時にGitHub Releasesの最新版を確認し、新しい版のAPKを自動でダウンロードします。端末の「不明なアプリのインストール」でこのアプリを許可すると、Android 12以降では端末が許可する条件で自動インストールします。Androidが確認を求める場合は標準のインストール画面が開きます。アプリの通常利用やオフライン起動は、更新確認が完了していなくても行えます。

ローカルから新しいリリースを開始する例:

```bash
git tag v1.3
git push origin v1.3
```

## 開発コマンド

Dockerを使わず個別に開発するときも、PostgreSQLはDockerで起動するのが簡単です。

```bash
docker compose up -d db
```

Backend（Go 1.22以上）:

```bash
cd backend
go mod download
DATABASE_URL='postgres://kakeibo:kakeibo@localhost:5432/kakeibo?sslmode=disable' go run ./cmd/server
go test ./...
```

Frontend（Node.js 20.9以上の20 LTS）:

```bash
cd frontend
npm install
npm test
npm run dev
npm run build
```

Android（JDK 17、Android SDK 35）:

```bash
cd android
./gradlew test
./gradlew assembleDebug
```

## API概要

主なエンドポイントは次の通りです。詳細は[API仕様](docs/api.md)を参照してください。

- `GET/POST /api/v1/expenses`
- `GET/PUT/DELETE /api/v1/expenses/{uuid}`
- `GET/POST /api/v1/categories`
- `PUT/DELETE /api/v1/categories/{uuid}`
- `GET /api/v1/summaries?period=month&date=2026-07-14`
- `POST /api/v1/sync`
- `GET/POST /api/v1/gambling/records`
- `POST /api/v1/gambling/sync`

WebのFX画面は `/fx`、集計画面は `/fx/summary` です。FXとギャンブルは一覧・同期APIを共有し、各クライアントで別々に集計します。

認証はMVPの対象外です。LAN外へポートを公開しないでください。
