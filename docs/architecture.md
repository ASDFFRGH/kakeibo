# 家計簿アプリ アーキテクチャ設計書

- Version: 1.2.0
- Status: Draft
- Last Updated: 2026-09-04

---

# 1. アーキテクチャ方針

本システムは以下の思想で設計する。

- Offline First
- Layered Architecture
- Clean Architecture
- API First
- Stateless Backend
- 将来のクラウド移行を考慮した構成

Androidアプリを中心とし、サーバーは同期およびPCからの管理画面を提供する。

---

# 2. システム全体構成

```
                     ┌─────────────────────┐
                     │    Web Browser      │
                     └──────────┬──────────┘
                                │
                                │ REST API
                                │
                    ┌───────────▼────────────┐
                    │       Go Backend        │
                    │                         │
                    │ Authentication (Future)│
                    │ Expense Service         │
                    │ Category Service        │
                    │ Sync Service            │
                    └───────────┬────────────┘
                                │
                                │ SQL
                                │
                    ┌───────────▼────────────┐
                    │      PostgreSQL        │
                    └────────────────────────┘


                  ▲

                  │ Android: 右上の「同期」
                  │ （全台帳・カテゴリを一括同期）

                  │

┌──────────────────────────────────────────┐
│             Android Application          │
│                                          │
│ Jetpack Compose                          │
│ ViewModel                                │
│ Repository                               │
│ Retrofit                                 │
│ Room Database                            │
└──────────────────────────────────────────┘
```

---

# 3. システム構成

システムは以下の3つのコンポーネントで構成する。

## Android

役割

- 家計簿入力
- ギャンブル・FX収支入力
- ローカル保存
- オフライン利用
- 同期

---

## Backend

役割

- REST API
- データ同期
- 永続化
- Web画面へのデータ提供

---

## Web

役割

- データ閲覧
- 編集
- 管理

---

# 4. Androidアーキテクチャ

MVVMを採用する。

```
Compose UI

↓

ViewModel

↓

Repository

↓

Room Database

↓

Retrofit

↓

REST API
```

---

## 各レイヤーの責務

### UI

責務

- 画面表示
- ユーザー操作受付

禁止事項

- SQL
- API呼び出し
- ビジネスロジック

---

### ViewModel

責務

- UI状態管理
- Repository呼び出し
- バリデーション

---

### Repository

責務

- Room
- API

両方を吸収する。

UIはRoomなのかAPIなのかを意識しない。

---

### Room

責務

ローカルデータ保存

唯一のローカルデータソース。

---

### Retrofit

責務

REST API通信

---

# 5. Backendアーキテクチャ

```
Controller

↓

Service

↓

Repository

↓

PostgreSQL
```

---

## Controller

責務

HTTPリクエスト

HTTPレスポンス

JSON変換

---

## Service

責務

ビジネスロジック

同期処理

バリデーション

---

## Repository

責務

SQL

DBアクセス

---

## Database

責務

永続化

---

# 6. Webアーキテクチャ

```
React Component

↓

API Client

↓

REST API
```

WebではDBへ直接アクセスしない。

必ずREST APIを経由する。

---

# 7. データの流れ

## 支出登録

```
ユーザー

↓

Compose

↓

ViewModel

↓

Repository

↓

Room
```

ここでは通信しない。

---

## 同期

```
Room

↓

Repository

↓

Retrofit

↓

REST API

↓

PostgreSQL
```

---

## PC表示

```
Browser

↓

REST API

↓

PostgreSQL
```

---

## 期間サマリー

Androidはオフライン利用を維持するため、Roomが返す未削除の支出を純粋な`SummaryCalculator`で集計する。

```
Room Expense Flow

↓

ViewModel UiState

↓

SummaryCalculator

↓

Compose SummaryScreen
```

WebはAPI Clientを経由して`GET /api/v1/summaries`を呼び出す。

```
Summary Page

↓

API Client

↓

Summary Service

↓

Expense Repository

↓

PostgreSQL
```

サマリーを永続化すると、支出更新時に集計値との整合性維持が必要になり同期競合も増えるため、専用テーブルは持たない。Androidとサーバーはそれぞれの支出データを同じ期間規則で都度集計する。

DBスキーマ、Roomスキーマ、同期ペイロードは変更しない。

家計簿・ギャンブル・FXの各カレンダー左上には、一覧アイコンで「サマリー」を、円グラフアイコンで「レポート」を共通メニューとして配置する。右上の「同期」は従来どおり全台帳・カテゴリを一括同期（Webは再取得）する。

家計簿のサマリーは月別・全期間を持つ。全期間の月別内訳は新しい月から並べ、月の選択でその月のサマリーへ遷移する。サマリーからレポートへ遷移するときは対象月を引き継ぐ。レポートは従来のサマリー画面を再利用し、Androidでは月別・年別のカテゴリ内訳と明細・カテゴリ分析、Webでは日別・週別・月別・年別の時間単位を表示する。

Androidの各レポートは `PeriodReport` に変換して共通画面で表示する。Webは `PeriodReportPage` で期間の操作と表示を共通化し、ギャンブル・FXは対象期間の記録を取得して台帳別に集計する。家計簿のサマリーはAndroidではRoomから、Webでは既存の収支・集計APIから算出する。

---

## カテゴリ別の月間予算（Android）

予算設定は同期対象の家計簿と分け、端末内の Room データベース `budgets.db` に保存する。`budget_limits` の主キーはカテゴリUUIDと対象月の組で、空文字は基本予算、`YYYY-MM` は指定月だけの個別設定を表す。基本予算と選択月の設定は同一トランザクションで更新する。予算設定の削除はこのテーブルだけに適用する。

`MainViewModel` は設定・カテゴリ・収支の変更を監視する。消費額は支出日とカテゴリUUIDを基準に集計し、残額を保存しない。支出の編集では同じUUIDを集計から外してから入力金額を加算する。通常の入力と固定費の記録は同じ超過判定と確認画面を使う。同期APIとWebの変更はない。

---

## ギャンブル・FX収支

ギャンブルとFXの記録は家計簿の`expenses`を再利用せず、Android RoomとPostgreSQLの`gambling_records`へ保存する。これにより既存の家計簿一覧・カテゴリ・サマリー・グラフから構造的に分離する。

```
Android GamblingScreen

↓

GamblingViewModel

↓

GamblingRepository

↓

Room gambling_records

↓ 手動同期

POST /api/v1/gambling/sync

↓

PostgreSQL gambling_records
```

AndroidとWebのトップタブは「家計簿」「ギャンブル」「FX」「全体サマリー」とし、各カレンダーの共通メニューからサマリーとレポートを開く。Webの家計簿は `/summary` を概要（サマリー）、`/report` をレポートとして使う。ギャンブルとFXの記録画面はそれぞれ `/gambling` と `/fx` にあり、それぞれの既存の `/summary` 集計画面と `/gambling/report`、`/fx/report` のレポート画面を持つ。

Androidの `LedgerRecords` とWebの `recordsByLedger` は、Roomまたは既存APIから読み込んだ記録を、種目ごとに必ずどちらか一方の台帳へ振り分ける。前後の空白を除いた `game_type` が全角・半角、大文字・小文字を問わず `FX` と一致する場合だけFXとする。ゴミ箱にも同じ規則を適用する。既存行の移動・複製や同期カーソルの変更は不要。

個別集計は台帳を指定して実行する。月別サマリーの内訳はギャンブルが種目別、FXが取引日別、全期間の内訳はどちらも月別とする。全体サマリーは月別・年別・全期間で家計簿と両台帳の収支を合算する。家計簿・ギャンブル・FXのチェックボックスは初期状態ですべてオンとし、オンの台帳だけを合計へ反映する。期間を切り替えても選択状態を保持し、すべてオフなら合計は0円とする。各台帳の内訳と個別合計は常に表示する。回収は収入、投資は支出として、各有効レコードを一度だけ計上する。集計専用のAPIやテーブルは持たない。

---

# 8. 同期方式

本システムでは双方向同期を採用する。

同期はユーザー操作で開始する。

自動同期は行わない。

家計簿の`POST /api/v1/sync`とギャンブル・FX共通の`POST /api/v1/gambling/sync`は、互いに独立した差分カーソルを使用する。ギャンブル記録を既存同期ペイロードへ追加せず、旧Androidが未知のデータを無視したまま家計簿カーソルを進めることを防ぐ。

---

## Android → Server

対象

- 新規
- 更新
- 削除

---

## Server → Android

対象

Androidのlast_synced_at以降に作成・更新・削除されたデータ

---

## 同期結果

同期完了後

Android

Server

両者のデータが一致する。

---

# 9. 同期アルゴリズム

同期開始

↓

Androidの未同期データ取得

↓

Serverへ送信

↓

Server保存

↓

Server最新データ取得

↓

Android更新

↓

同期完了

---

# 10. シーケンス図

```
Android

│

│ Sync

▼

Repository

│

│ POST /sync

▼

Backend

│

│ 保存

▼

PostgreSQL

│

│ 最新データ取得

▲

Backend

▲

Repository

▲

Android

Room更新
```

---

# 11. UUID

同期対象の全レコードにUUIDを持たせる。

UUIDはデータ作成側で生成する。

サーバーはUUIDをキーとして同期する。

これにより

- 重複登録防止
- 将来のクラウド対応
- データ移行

を容易にする。

---

# 12. 論理削除

削除は物理削除しない。

deleted_at

を設定する。

同期では削除情報も送信する。

削除済みデータはAndroidとWebのゴミ箱に表示する。復元時は`deleted_at`をNULLへ戻して`updated_at`を更新し、Androidでは`is_synced = false`として次回同期対象にする。

削除済みカテゴリを参照する支出を復元する場合は、参照整合性を保つためカテゴリも同一処理内で復元する。サーバーでは単一SQL、AndroidではRoomトランザクションで実行する。

---

# 13. 更新日時

各データは

created_at

updated_at

deleted_at

を保持する。

MVPではupdated_atが新しいデータを優先する。

同一updated_atの場合はサーバー側のデータを優先する。

---

# 14. エラー処理

同期途中で失敗した場合

Roomは更新しない。

同期状態を変更しない。

ユーザーへエラー表示する。

再同期可能とする。

---

# 15. 将来の競合解決

初期リリースでは

複雑な手動競合解決画面は実装しない。

同一データをAndroidとWebで同時編集した場合はupdated_atが新しいデータを採用する。

将来的には

updated_at

Version

を利用した競合解決を追加する。

---

# 16. クラウド移行

現在

```
Android

↓

MacBook

↓

PostgreSQL
```

将来

```
Android

↓

Cloud

↓

PostgreSQL
```

BackendのURL変更のみで移行可能とする。

Android側のRepository設計は変更しない。

---

# 17. セキュリティ

MVPでは認証を実装しない。

将来的に

- JWT
- OAuth
- Firebase Authentication

を追加可能な構成とする。

---

# 18. ログ

Backend

- Access Log
- Error Log

Android

- Debug Log

本番では個人情報をログへ出力しない。

---

# 19. 拡張性

以下を容易に追加できること。

- OCR
- AI分析
- 自動同期
- Push通知
- CSV出力
- Parquet出力
- 家族共有
- 銀行連携
- クレジットカード連携

Repository・Service層を中心に拡張する。

---

# 20. アーキテクチャ原則

- UIはビジネスロジックを持たない
- DBアクセスはRepositoryのみ
- SQLはRepositoryのみ
- Serviceはビジネスロジックのみ
- APIはRESTで統一
- UUIDによる同期
- カテゴリもUUIDで同期
- 論理削除を採用
- Offline Firstを維持する
- 将来のクラウド移行を考慮する
- Android・Backend・Webを疎結合に保つ
