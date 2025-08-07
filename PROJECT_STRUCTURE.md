# プロジェクト構造とファイル構成

このドキュメントでは、Redis統合を持つKinesis Lambda データプロセッサーのプロジェクト構造、ファイル構成、およびナビゲーションガイドについて包括的な概要を提供します。

## 📁 プロジェクト概要

```
kinesis-lambda-processor/
├── 📋 README.md                           # メインプロジェクトドキュメント
├── 📋 PROJECT_STRUCTURE.md                # このファイル - プロジェクト構成ガイド
├── 🔧 build.gradle                        # Gradleビルド設定と依存関係
├── 🐳 docker-compose.yml                  # ローカル開発用LocalStack設定
├── 📊 sample-data.csv                     # サンプルテストデータ（果物と色）
├── 📁 docs/                               # ドキュメントディレクトリ
│   ├── 🧪 TESTING_GUIDE.md               # ユニットテストの概念と実践
│   ├── 🔴 REDIS_ELASTICACHE_GUIDE.md     # Redis統合とキャッシングガイド
│   └── 📈 JACOCO_COVERAGE_GUIDE.md       # JaCoCoによるテストカバレッジ分析
├── 📁 gradle/                             # Gradleラッパー設定
│   └── wrapper/
│       ├── gradle-wrapper.properties      # Gradleバージョンと配布設定
│       └── gradle-wrapper.jar            # Gradleラッパー JAR（自動生成）
├── 🚀 gradlew                             # Gradleラッパースクリプト（Unix/macOS）
├── 🚀 gradlew.bat                         # Gradleラッパースクリプト（Windows）
├── 📁 src/                                # ソースコードディレクトリ
│   ├── main/java/com/example/            # メインアプリケーションコード
│   │   ├── ⚡ KinesisLambdaHandler.java   # メインLambda関数ハンドラー
│   │   ├── 🔄 DataTransformer.java       # データ変換用ビジネスロジック
│   │   └── 🔴 RedisService.java          # Redis操作とキャッシングサービス
│   └── test/java/com/example/            # テストコードディレクトリ
│       ├── 🧪 KinesisLambdaHandlerTest.java        # Lambdaハンドラーユニットテスト
│       ├── 🧪 DataTransformerTest.java             # データ変換ユニットテスト
│       ├── 🧪 RedisServiceTest.java                # Redisサービスユニットテスト
│       ├── 🛠️ TestDataBuilder.java                # テストデータ作成ユーティリティ
│       └── 🐳 LocalStackTestConfiguration.java     # LocalStackテストセットアップ
└── 📁 .git/                              # Gitリポジトリメタデータ（隠しフォルダ）
```

## 📋 ファイルの説明と目的

### ルートレベルファイル

#### `README.md`
**目的**: メインプロジェクトドキュメントとエントリーポイント
**内容**:
- プロジェクト概要と機能
- クイックスタートガイド
- ビルドとデプロイメント手順
- 環境セットアップ要件
- アーキテクチャ概要

#### `build.gradle`
**目的**: Gradleビルド設定と依存関係管理
**内容**:
- Java 21設定
- AWS Lambda依存関係（Core、Events、S3 SDK）
- Redis依存関係（Jedis、Spring Data Redis）
- テストフレームワークセットアップ（JUnit 5、Mockito、AssertJ）
- JaCoCoカバレッジ設定
- 統合テスト用TestContainers

#### `docker-compose.yml`
**目的**: ローカルAWSサービスエミュレーション用LocalStack設定
**内容**:
- LocalStackサービス設定（S3、Kinesis、Lambda）
- テスト用環境変数
- ポートマッピングとネットワーク設定

#### `sample-data.csv`
**目的**: 開発とデモンストレーション用テストデータ
**内容**: 変換テスト用の10行の果物と色データ

### ドキュメントディレクトリ (`docs/`)

#### `TESTING_GUIDE.md` (350+ 行)
**目的**: 初心者向け包括的ユニットテストガイド
**主要トピック**:
- ユニットテストの基本概念とAAAパターン
- Mockitoによるモッキング戦略
- JUnit 5機能とアノテーション
- AWSサービス用LocalStack統合
- テストデータビルダーとユーティリティ
- ベストプラクティスと一般的な落とし穴

#### `REDIS_ELASTICACHE_GUIDE.md` (600+ 行)
**目的**: 完全なRedis/ElastiCache統合ドキュメント
**主要トピック**:
- Lambda関数用Redisの概念と利点
- キャッシング戦略と重複検出
- コネクションプーリングとエラーハンドリング
- モックを使ったRedis操作のユニットテスト
- 本番環境でのデプロイメントと監視
- パフォーマンス最適化とトラブルシューティング

#### `JACOCO_COVERAGE_GUIDE.md` (500+ 行)
**目的**: テストカバレッジ分析と可視化ガイド
**主要トピック**:
- JaCoCoセットアップと設定
- カバレッジメトリクス（行、分岐、メソッド、命令）
- HTMLレポートナビゲーションと解釈
- カバレッジ閾値とビルド統合
- CI/CDパイプライン統合
- 意味のあるカバレッジのためのベストプラクティス

### ソースコード構造

#### メインアプリケーション (`src/main/java/com/example/`)

**`KinesisLambdaHandler.java`** - メインLambda関数
- **目的**: AWS Lambdaエントリーポイントとリクエストハンドラー
- **機能**:
  - Kinesisイベント処理
  - MDC（相関ID）による構造化ログ
  - キャッシングと重複検出のためのRedis統合
  - エラーハンドリングとパフォーマンス監視
  - 外部依存関係のヘルスチェック
- **主要メソッド**:
  - `handleRequest()`: メインLambda実行メソッド
  - `uploadToS3()`: メタデータ付きS3アップロード
  - `generateRecordHashes()`: 重複検出用SHA-256ハッシュ化
  - `performHealthChecks()`: 起動時の依存関係検証

**`DataTransformer.java`** - ビジネスロジック
- **目的**: データ変換のための純粋なビジネスロジック
- **機能**:
  - Base64デコードとJSON解析
  - 行番号の追加（1からN）
  - ISO形式でのタイムスタンプ追加
  - ヘッダー付きCSV生成
  - 優雅な劣化を伴うエラーハンドリング
- **主要メソッド**:
  - `transformRecords()`: メイン変換パイプライン
  - `convertToCsv()`: CSV形式変換
  - `generateS3Key()`: タイムスタンプ付きS3キー生成

**`RedisService.java`** - キャッシング層
- **目的**: Redis操作とコネクション管理
- **機能**:
  - Jedisによるコネクションプーリング
  - 処理統計のキャッシング
  - 重複レコード検出
  - 日次カウンター管理
  - ヘルスモニタリングとサーキットブレーカーパターン
- **主要メソッド**:
  - `cacheProcessingStats()`: 処理メトリクスの保存
  - `hasRecentlyProcessedRecords()`: 重複検出
  - `markRecordsAsProcessed()`: 処理済みレコードハッシュのキャッシュ
  - `isHealthy()`: Redis接続性チェック

#### テストコード (`src/test/java/com/example/`)

**`KinesisLambdaHandlerTest.java`** - 統合テスト
- **目的**: 全依存関係をモックしたLambdaハンドラーのテスト
- **機能**:
  - エンドツーエンド処理フローの検証
  - Redisの障害復旧テスト
  - 重複検出シナリオテスト
  - エラーハンドリングとログ出力の検証
- **テストカテゴリ**:
  - 正常な処理シナリオ
  - Redis接続障害
  - 重複レコード処理
  - パフォーマンスメトリクス検証

**`DataTransformerTest.java`** - ビジネスロジックテスト
- **目的**: データ変換ロジックの分離テスト
- **機能**:
  - 単一および複数レコード処理
  - 無効なデータでのエラーハンドリング
  - CSV生成の検証
  - エッジケース処理（空データ、無効JSON）
- **テストカテゴリ**:
  - ハッピーパス変換
  - エラー回復シナリオ
  - 入力検証
  - 出力形式検証

**`RedisServiceTest.java`** - キャッシング層テスト
- **目的**: モックされたJedisでのRedis操作テスト
- **機能**:
  - モックによる全Redis操作のテスト
  - 接続障害シミュレーション
  - JSONシリアライゼーションエラーハンドリング
  - リソース管理の検証
- **テストカテゴリ**:
  - 成功したキャッシング操作
  - 接続障害の回復力
  - データのシリアライゼーション/デシリアライゼーション
  - リソースクリーンアップの検証

**`TestDataBuilder.java`** - テストユーティリティ
- **目的**: テストデータ作成用ビルダーパターン
- **機能**:
  - Kinesisイベント作成
  - Base64 JSONレコード生成
  - Redisテストデータヘルパー
  - テストデータ構築のフルエントAPI

**`LocalStackTestConfiguration.java`** - 統合セットアップ
- **目的**: 統合テスト用LocalStackコンテナ設定
- **機能**:
  - LocalStackコンテナライフサイクル管理
  - テスト用AWSクライアント設定
  - テスト用S3バケット作成

## 🏗️ アーキテクチャとデータフロー

```
┌─────────────────┐    ┌─────────────────┐    ┌─────────────────┐
│   AWS Kinesis   │────▶│ Lambdaハンドラー │────▶│      AWS S3     │
│  データストリーム │    │                 │    │     バケット     │
└─────────────────┘    └─────────────────┘    └─────────────────┘
                              │
                              ▼
                       ┌─────────────────┐
                       │ Redis/ElastiCache│
                       │   (キャッシング)  │
                       └─────────────────┘
```

### 処理フロー:
1. **Kinesisイベント** → LambdaがBase64エンコードされたJSONレコードを受信
2. **重複チェック** → 最近処理されたレコードのRedis検索
3. **データ変換** → 行番号とタイムスタンプの追加
4. **CSV生成** → ヘッダー付きCSV形式への変換
5. **S3アップロード** → タイムスタンプ付きパスとメタデータで保存
6. **結果キャッシュ** → 統計の保存とレコードの処理済みマーク

## 🧪 テスト戦略

### テストピラミッド実装:
- **ユニットテスト（高速）**: モックを使用したビジネスロジックテスト
- **統合テスト（中速）**: コンポーネント相互作用テスト
- **契約テスト（低速）**: 外部サービスインターフェース検証

### カバレッジ目標:
- **プロジェクト全体**: 80%行カバレッジ、75%分岐カバレッジ
- **個別クラス**: 85%行カバレッジ最小値
- **重要メソッド**: 90%行カバレッジ最小値

### モック戦略:
- **AWSサービス**: ユニットテストではモック、統合テストではLocalStack
- **Redis操作**: ユニットテスト用モックJedis
- **外部依存関係**: テスト分離確保のため全てモック

## 🚀 ビルドとデプロイメント

### ローカル開発:
```bash
# AWSサービス用LocalStack開始
docker-compose up -d

# カバレッジ付きテスト実行
./gradlew test jacocoTestReport

# デプロイパッケージビルド
./gradlew build

# クリーンアンドリビルド
./gradlew clean build
```

### CI/CD統合:
- **カバレッジレポート**: SonarQube、Codecov用XML形式
- **ビルド成果物**: AWS Lambdaデプロイ用JARファイル
- **テスト結果**: CIプラットフォーム用JUnit XML

## 📚 ドキュメントナビゲーション

### 新規開発者向け:
1. **開始**: `README.md` - プロジェクト概要
2. **次に読む**: `docs/TESTING_GUIDE.md` - テストの基礎
3. **深掘り**: `docs/REDIS_ELASTICACHE_GUIDE.md` - キャッシング概念
4. **分析**: `docs/JACOCO_COVERAGE_GUIDE.md` - カバレッジ分析

### DevOps/デプロイメント向け:
1. **ビルド**: `build.gradle` - 依存関係とビルド設定
2. **ローカルテスト**: `docker-compose.yml` - LocalStackセットアップ
3. **監視**: 本番監視のためのRedisとカバレッジドキュメント

### コードレビュー向け:
1. **メインロジック**: `src/main/java/` - アプリケーションコード
2. **テストカバレッジ**: `src/test/java/` - テスト実装
3. **品質メトリクス**: `build/reports/jacoco/` のJaCoCoレポート

この構造により、懸念の明確な分離、包括的なドキュメント、および本番環境対応のサーバーレスアプリケーションのための保守可能なテストカバレッジを提供します。