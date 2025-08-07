# 🚀 Kinesis Lambda データプロセッサー with Redis連携

[![Java](https://img.shields.io/badge/Java-21-orange.svg)](https://openjdk.java.net/projects/jdk/21/)
[![Gradle](https://img.shields.io/badge/Gradle-8.5-blue.svg)](https://gradle.org/)
[![AWS Lambda](https://img.shields.io/badge/AWS-Lambda-orange.svg)](https://aws.amazon.com/lambda/)
[![Redis](https://img.shields.io/badge/Redis-ElastiCache-red.svg)](https://redis.io/)
[![Coverage](https://img.shields.io/badge/Coverage-JaCoCo-green.svg)](https://www.jacoco.org/)

Amazon Kinesisストリームからデータを処理し、行番号とタイムスタンプで変換を行い、重複検出と分析のためにRedis/ElastiCacheに結果をキャッシュし、処理済みデータをCSVファイルとしてAmazon S3に保存する本格的な本番環境対応Java Lambda関数です。

## 📑 目次

- [🎯 **プロジェクト概要**](#-プロジェクト概要) - 高レベルアーキテクチャと主要機能
- [✨ **主要機能**](#-主要機能) - このプロジェクトが提供する機能
- [🏗️ **アーキテクチャ**](#️-アーキテクチャ) - システム設計とデータフロー
- [📁 **プロジェクト構造**](#-プロジェクト構造) - ファイル構成とナビゲーション
- [🚀 **クイックスタート**](#-クイックスタート) - 数分で開始する方法
- [🔧 **前提条件**](#-前提条件) - 必要なツールとサービス
- [⚙️ **環境設定**](#️-環境設定) - 設定とデプロイメント
- [🧪 **テスト戦略**](#-テスト戦略) - 包括的なテストアプローチ
- [📈 **カバレッジ分析**](#-カバレッジ分析) - JaCoCoによるテストカバレッジ
- [🔴 **Redis連携**](#-redis連携) - キャッシングと重複検出
- [📊 **監視・ログ**](#-監視ログ) - 可観測性機能
- [🔧 **ビルド・デプロイ**](#-ビルドデプロイ) - ビルドプロセスとデプロイガイド
- [📚 **ドキュメント**](#-ドキュメント) - 詳細ガイドとリファレンス
- [🤝 **コントリビューション**](#-コントリビューション) - 開発ワークフローと標準
- [📄 **ライセンス**](#-ライセンス) - 利用条件

## 🎯 プロジェクト概要

このプロジェクトは、AWS Lambda、Kinesis、S3、Redis/ElastiCacheを使用した**本番環境対応のサーバーレスデータ処理パイプライン**を実証します。現代的なJava開発実践、包括的なテスト戦略、エンタープライズグレードの監視・キャッシングソリューションを紹介しています。

### 🎪 **デモシナリオ**
Lambda関数は、Kinesisストリームから果物と色のデータを処理します：
```
入力:  {"fruit": "apple", "color": "red"}
出力:  apple,red,1,2023-12-01T10:30:15.123  (行番号とタイムスタンプを含むCSV)
```

### 🎯 **ビジネス価値**
- **データ変換**: 連続する行番号と処理タイムスタンプの追加
- **重複防止**: Redisベースの重複排除により再処理を防止
- **分析対応**: データ分析用の構造化CSV出力
- **監視**: 包括的なログと性能メトリクス
- **スケーラビリティ**: 自動スケーリング機能付きサーバーレスアーキテクチャ

## ✨ 主要機能

### 🔄 **データ処理機能**
- **Kinesis統合**: AWS Kinesisからのストリーミングデータ処理
- **Base64デコード**: KinesisのBase64エンコードデータの処理
- **JSON解析**: 柔軟なJSONデータ構造のサポート
- **行番号付与**: 1からNまでの連続番号付け
- **タイムスタンプ追加**: ISO形式の処理タイムスタンプ
- **CSV生成**: ヘッダー付きの構造化出力

### 🔴 **Redis/ElastiCache統合**
- **重複検出**: SHA-256ハッシュによる再処理防止
- **処理統計**: 性能メトリクスと分析データ
- **日次カウンター**: Lambda呼び出し間でのボリューム追跡
- **コネクションプーリング**: 最適化されたRedisコネクション管理
- **サーキットブレーカー**: Redisが利用できない場合の優雅な劣化
- **ヘルスモニタリング**: Redis接続チェック

### 🧪 **テストの優秀性**
- **ユニットテスト**: モックした依存関係での25以上のテストケース
- **統合テスト**: AWSサービステスト用LocalStack
- **カバレッジ分析**: 80%以上のカバレッジ目標を持つJaCoCo
- **エラーシナリオ**: 包括的な障害テスト
- **テストデータビルダー**: 再利用可能なテストユーティリティ
- **パフォーマンステスト**: 処理時間検証

### 📊 **可観測性**
- **構造化ログ**: 相関IDを含むMDC
- **パフォーマンスメトリクス**: 処理時間とレコード数
- **エラーコンテキスト**: デバッグ用詳細エラー情報
- **ヘルスチェック**: 外部依存関係の起動時検証
- **リクエスト追跡**: エンドツーエンドリクエスト追跡

## 🏗️ アーキテクチャ

```mermaid
graph TD
    A[AWS Kinesis Stream] -->|Base64 JSONレコード| B[Lambda関数]
    B -->|重複チェック| C[Redis/ElastiCache]
    B -->|データ変換| D[データ変換器]
    D -->|行番号・タイムスタンプ追加| E[CSV生成器]
    E -->|CSVアップロード| F[Amazon S3]
    B -->|統計キャッシュ| C
    B -->|処理メトリクス保存| G[CloudWatch Logs]
    
    style A fill:#ff9900
    style B fill:#ff9900
    style C fill:#dc382d
    style F fill:#569a31
    style G fill:#ff9900
```

### **データフロー:**
1. **Kinesisストリーム** → JSONレコードを受信してBase64エンコード
2. **Lambdaトリガー** → 関数がレコードのバッチを処理
3. **重複チェック** → SHA-256ハッシュを使用したRedis検索
4. **データ変換** → 行番号とタイムスタンプの追加
5. **CSV変換** → ヘッダー付きデータ構造化
6. **S3保存** → タイムスタンプ付きパスでアップロード: `processed-data/YYYY/MM/DD/HH-mm-ss/`
7. **キャッシュ更新** → 処理統計の保存とレコードの処理済みマーク

## 📁 プロジェクト構造

```
kinesis-lambda-processor/
├── 📋 README.md                    # このファイル - プロジェクト概要とガイド
├── 📋 PROJECT_STRUCTURE.md         # 詳細なファイル構成ガイド
├── 🔧 build.gradle                 # Gradleビルド設定と依存関係
├── 🐳 docker-compose.yml           # ローカルAWSサービス用LocalStack
├── 📊 sample-data.csv              # サンプルテストデータ（10行の果物/色）
├── 📁 docs/                        # 包括的なドキュメント
│   ├── 🧪 TESTING_GUIDE.md         # 初心者向けユニットテストガイド（350行以上）
│   ├── 🔴 REDIS_ELASTICACHE_GUIDE.md # Redis統合詳細解説（600行以上）
│   └── 📈 JACOCO_COVERAGE_GUIDE.md # カバレッジ分析ガイド（500行以上）
├── 📁 src/main/java/com/example/   # アプリケーションソースコード
│   ├── ⚡ KinesisLambdaHandler.java # Redis統合付きメインLambda関数
│   ├── 🔄 DataTransformer.java     # データ変換ビジネスロジック
│   └── 🔴 RedisService.java        # Redis操作とキャッシング
└── 📁 src/test/java/com/example/   # 包括的なテストスイート
    ├── 🧪 KinesisLambdaHandlerTest.java      # モック付きLambdaハンドラーテスト
    ├── 🧪 DataTransformerTest.java           # ビジネスロジックユニットテスト
    ├── 🧪 RedisServiceTest.java              # Redis操作テスト
    ├── 🛠️ TestDataBuilder.java               # テストデータ作成ユーティリティ
    └── 🐳 LocalStackTestConfiguration.java   # LocalStack統合設定
```

## 🚀 クイックスタート

### 1️⃣ **クローンとビルド**
```bash
git clone https://github.com/your-username/kinesis-lambda-processor.git
cd kinesis-lambda-processor

# プロジェクトをビルド
./gradlew build
```

### 2️⃣ **カバレッジ付きテスト実行**
```bash
# 全テスト実行とカバレッジレポート生成
./gradlew test jacocoTestReport

# カバレッジレポート表示
open build/reports/jacoco/test/html/index.html
```

### 3️⃣ **LocalStackによるローカル開発**
```bash
# LocalStack起動（AWSサービスをローカルで）
docker-compose up -d

# LocalStackが実行中か確認
curl http://localhost:4566/health

# 統合テスト実行
./gradlew test --tests "*LocalStack*"

# LocalStack停止
docker-compose down
```

### 4️⃣ **AWS Lambdaへのデプロイ**
```bash
# デプロイパッケージビルド
./gradlew build

# AWS LambdaへJARアップロード
aws lambda create-function \
  --function-name kinesis-data-processor \
  --runtime java21 \
  --handler com.example.KinesisLambdaHandler::handleRequest \
  --zip-file fileb://build/libs/kinesis-lambda-processor-1.0.0.jar
```

## 🔧 前提条件

### **必要ツール**
- ☕ **Java 21** - 最新機能を持つ最新LTSバージョン
- 🐘 **Gradle 8.5+** - ビルド自動化と依存関係管理
- 🐳 **Docker** - LocalStackとRedisコンテナ用
- ☁️ **AWS CLI** - デプロイとAWSサービス連携用

### **AWSサービス**
- 🌊 **Amazon Kinesis** - データストリーミングサービス
- ⚡ **AWS Lambda** - サーバーレスコンピュートプラットフォーム
- 🗄️ **Amazon S3** - 処理済みデータのオブジェクトストレージ
- 🔴 **Amazon ElastiCache** - 管理型Redisサービス

### **開発ツール（推奨）**
- 💡 **IntelliJ IDEA** または **VS Code** - Javaサポート付きIDE
- 🔧 **AWS SAM CLI** - ローカルLambdaテスト
- 📊 **Postman** - APIテスト（RESTエンドポイント用）

## ⚙️ 環境設定

### **Lambda環境変数**
```bash
# 必須
S3_BUCKET=your-processing-bucket

# オプショナルRedis設定
REDIS_HOST=your-elasticache-cluster.cache.amazonaws.com
REDIS_PORT=6379
REDIS_PASSWORD=your-secure-password  # AUTH有効時
```

### **AWS IAM権限**
```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Effect": "Allow",
      "Action": [
        "kinesis:GetRecords",
        "kinesis:GetShardIterator",
        "kinesis:DescribeStream",
        "kinesis:ListStreams"
      ],
      "Resource": "arn:aws:kinesis:*:*:stream/your-stream-name"
    },
    {
      "Effect": "Allow",
      "Action": [
        "s3:PutObject",
        "s3:PutObjectAcl"
      ],
      "Resource": "arn:aws:s3:::your-processing-bucket/*"
    }
  ]
}
```

### **VPC設定（ElastiCache用）**
```yaml
VpcConfig:
  SecurityGroupIds:
    - sg-lambda-redis-access
  SubnetIds:
    - subnet-private-a
    - subnet-private-b
```

## 🧪 テスト戦略

### **テストピラミッド**
```
    🔺 統合テスト（LocalStack）
   🔺🔺 コンポーネントテスト（モック依存関係）
  🔺🔺🔺 ユニットテスト（純粋ビジネスロジック）
```

### **カバレッジ目標**
- **全体プロジェクト**: 80%行カバレッジ、75%分岐カバレッジ
- **個別クラス**: 85%行カバレッジ最小値
- **重要メソッド**: 90%行カバレッジ（DataTransformer、RedisService）

### **テストカテゴリ**
```bash
# 全テスト実行
./gradlew test

# 特定のテストカテゴリ実行
./gradlew test --tests "*Unit*"        # 純粋ユニットテスト
./gradlew test --tests "*Integration*"  # LocalStackテスト
./gradlew test --tests "*Redis*"        # Redis特化テスト

# 特定のJVM引数で実行
./gradlew test -Dspring.profiles.active=test
```

### **テスト機能**
- ✅ **モック戦略**: 全外部依存関係をモック
- ✅ **エラーシナリオ**: 接続障害、無効データ、タイムアウト
- ✅ **エッジケース**: 空データ、不正JSON、大容量データセット
- ✅ **パフォーマンス**: 処理時間検証とメトリクス
- ✅ **リソース管理**: コネクション清理検証

## 📈 カバレッジ分析

### **JaCoCo統合**
```bash
# HTMLカバレッジレポート生成
./gradlew jacocoTestReport

# カバレッジ閾値強制（目標を下回るとビルド失敗）
./gradlew jacocoTestCoverageVerification

# 詳細カバレッジ表示
open build/reports/jacoco/test/html/index.html
```

### **カバレッジレポート**
- **HTMLレポート**: 色分けされた行ごとの視覚的カバレッジ
- **XMLレポート**: CI/CD統合用（SonarQube、Codecov）
- **CSVレポート**: データ分析とトレンド用

### **カバレッジメトリクス**
- **行カバレッジ**: 実行されたコード行の割合
- **分岐カバレッジ**: テストされた条件分岐の割合
- **メソッドカバレッジ**: 呼び出されたメソッドの割合
- **命令カバレッジ**: 実行されたバイトコード命令の割合

## 🔴 Redis統合

### **キャッシング機能**
- **処理統計**: 1時間TTLでのパフォーマンスメトリクス
- **重複検出**: 1時間TTLでのSHA-256レコードハッシュ
- **日次カウンター**: 24時間TTLでの処理ボリューム
- **デバッグデータ**: 5分TTLでの変換データキャッシュ

### **コネクション管理**
```java
// Jedisコネクションプーリング
JedisPoolConfig config = new JedisPoolConfig();
config.setMaxTotal(20);      // 最大コネクション数
config.setMaxIdle(10);       // アイドルコネクション数
config.setTestOnBorrow(true); // 借用時検証
```

### **エラーハンドリング**
- **サーキットブレーカー**: ヘルスチェックと優雅な劣化
- **リトライロジック**: 指数バックオフによる自動リトライ
- **フォールバック戦略**: Redis利用不可時も処理継続

## 📊 監視・ログ

### **構造化ログ**
```java
// 相関用MDC（Mapped Diagnostic Context）
MDC.put("correlationId", UUID.randomUUID().toString());
MDC.put("processingId", "kinesis-" + timestamp);
logger.info("処理レコード数: {}", recordCount);
```

### **ログ出力フォーマット**
```
2023-12-01 10:30:15.123 INFO [correlationId=abc123, processingId=kinesis-1701427815-xyz789] 
KinesisLambdaHandler - 5件のレコードのデータ変換開始
```

### **パフォーマンスメトリクス**
- **処理時間**: エンドツーエンドLambda実行時間
- **レコードスループット**: 秒あたり処理レコード数
- **エラー率**: 失敗した変換とRedis操作
- **S3アップロード時間**: ファイルアップロードパフォーマンス

### **ヘルスチェック**
- **Redis接続**: PING/PONG検証
- **S3バケットアクセス**: HEADバケット操作
- **メモリ使用量**: JVMヒープ監視
- **コネクションプール**: Jedisプール統計

## 🔧 ビルド・デプロイ

### **ローカルビルド**
```bash
# クリーンとビルド
./gradlew clean build

# テスト無しでビルド（高速）
./gradlew assemble

# 特定プロファイルでビルド
./gradlew build -Pprofile=production
```

### **AWS Lambdaデプロイ**
```bash
# Lambda用パッケージ
./gradlew build

# AWS CLIでデプロイ
aws lambda update-function-code \
  --function-name kinesis-data-processor \
  --zip-file fileb://build/libs/kinesis-lambda-processor-1.0.0.jar

# SAMでデプロイ（推奨）
sam build
sam deploy --guided
```

### **CI/CDパイプライン例**
```yaml
# GitHub Actions
name: ビルドテスト
on: [push, pull_request]
jobs:
  test:
    runs-on: ubuntu-latest
    steps:
    - uses: actions/checkout@v3
    - name: JDK 21セットアップ
      uses: actions/setup-java@v3
      with:
        java-version: '21'
    - name: カバレッジ付きテスト実行
      run: ./gradlew test jacocoTestReport
    - name: Codecovにカバレッジアップロード
      uses: codecov/codecov-action@v3
```

## 📚 ドキュメント

### **📖 詳細ガイド**
| ドキュメント | 目的 | 行数 | 対象読者 |
|----------|---------|--------|-----------------|
| [🧪 **テストガイド**](docs/TESTING_GUIDE.md) | ユニットテストの基礎とベストプラクティス | 350+ | テスト初心者の開発者 |
| [🔴 **Redisガイド**](docs/REDIS_ELASTICACHE_GUIDE.md) | 完全なRedis/ElastiCache統合 | 600+ | 全開発者とDevOps |
| [📈 **カバレッジガイド**](docs/JACOCO_COVERAGE_GUIDE.md) | JaCoCoセットアップとカバレッジ分析 | 500+ | QAエンジニアとテックリード |
| [📁 **構造ガイド**](PROJECT_STRUCTURE.md) | プロジェクト構成とナビゲーション | 200+ | 新チームメンバー |

### **🎯 クイックリファレンス**
- **APIドキュメント**: `build/docs/javadoc/`に生成されたJavadoc
- **ビルドスクリプト**: `build.gradle`のGradleタスクと設定
- **環境設定**: ローカル開発用Docker Compose
- **サンプルデータ**: `sample-data.csv`のテストデータ例

### **📋 チートシート**
```bash
# よく使うコマンド
./gradlew test                    # 全テスト実行
./gradlew jacocoTestReport       # カバレッジ生成
./gradlew build                  # デプロイパッケージビルド
docker-compose up -d             # LocalStack起動
./gradlew test --info           # 詳細テスト出力
```

## 🤝 コントリビューション

### **開発ワークフロー**
1. **Fork** リポジトリをフォーク
2. **Create** 機能ブランチ作成: `git checkout -b feature/amazing-feature`
3. **Write** 変更のテストを記述
4. **Run** 完全テストスイート実行: `./gradlew test jacocoTestReport`
5. **Ensure** カバレッジ目標を満たす（80%以上の行カバレッジ）
6. **Commit** 説明的なメッセージでコミット
7. **Push** ブランチにプッシュ: `git push origin feature/amazing-feature`
8. **Open** プルリクエストを開く

### **コード標準**
- **Javaコードスタイル**: Google Java Style Guide
- **テスト命名**: `methodName_scenario_expectedBehavior`
- **コミットメッセージ**: Conventional Commitsフォーマット
- **ドキュメント**: 新機能の関連ガイド更新

### **プルリクエスト要件**
- ✅ 全テスト合格
- ✅ カバレッジ目標達成（80%以上行、75%以上分岐）
- ✅ SonarQube重大問題なし
- ✅ ドキュメント更新
- ✅ CHANGELOG.md更新

## 📄 ライセンス

このプロジェクトは**MITライセンス**の下でライセンスされています - 詳細は[LICENSE](LICENSE)ファイルを参照してください。

---

## 🎉 **始める準備はできましたか？**

1. **📖 [テストガイド](docs/TESTING_GUIDE.md)を読んで**テスト哲学を理解
2. **🔴 [Redis統合](docs/REDIS_ELASTICACHE_GUIDE.md)を探索して**キャッシング概念を学習
3. **📈 [カバレッジ分析](docs/JACOCO_COVERAGE_GUIDE.md)をチェックして**品質メトリクスを確認
4. **🚀 [クイックスタート](#-クイックスタート)に従って**最初のテストを実行

**質問がありますか？** issueを開くか、`docs/`ディレクトリの包括的なドキュメントをチェックしてください！

---

*🤖 このプロジェクトは[Claude Code](https://claude.ai/code)で構築されました - 現代的なJava開発実践、包括的なテスト戦略、本番環境対応のAWSサーバーレスアーキテクチャを実証しています。*