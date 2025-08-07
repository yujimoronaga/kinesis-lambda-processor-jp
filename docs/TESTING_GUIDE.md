# Java Lambda関数のユニットテストガイド

このガイドでは、ユニットテストの概念と、Java Lambda関数を効果的にテストする方法について説明します。

## 目次
1. [ユニットテストとは？](#ユニットテストとは)
2. [LocalStackの概要](#localstackの概要)
3. [テストフレームワークのセットアップ](#テストフレームワークのセットアップ)
4. [ユニットテストの概念](#ユニットテストの概念)
5. [テスト例の解説](#テスト例の解説)
6. [テストの実行](#テストの実行)
7. [ベストプラクティス](#ベストプラクティス)

## ユニットテストとは？

**ユニットテスト**は、アプリケーションの個々のコンポーネント（ユニット）を分離してテストするソフトウェアテスト手法です。各テストは、単一の関数やメソッドに焦点を当てて、正しく動作することを検証します。

### 主な利点：
- **迅速なフィードバック**: 開発の早い段階でバグを捉える
- **ドキュメント**: テストはコードの動作を示す生きたドキュメントとして機能
- **リファクタリングの安全性**: 変更が既存機能を壊さないことを保証
- **設計改善**: テスト可能なコードを書くことでより良いソフトウェアアーキテクチャに繋がる

### ユニットテスト vs 統合テスト：
- **ユニットテスト**: 個々のコンポーネントを分離してテスト（高速、信頼性が高い）
- **統合テスト**: コンポーネントが連携して動作する様子をテスト（低速、複雑）

## LocalStackの概要

**LocalStack**は、テストと開発のためにローカルでAWSサービスを実行するクラウドサービスエミュレータです。

### LocalStackを使用する理由
- **AWSコストなし**: 料金を気にせずAWSサービスをテスト
- **高速開発**: 実際のAWSへのネットワーク遅延なし
- **一貫した環境**: 異なるマシン間で同じ動作
- **オフライン開発**: インターネット接続なしでの作業

### サポートされるサービス：
- S3（Simple Storage Service）
- Lambda
- Kinesis
- DynamoDB
- その他多数...

## テストフレームワークのセットアップ

プロジェクトでは複数のテストライブラリを使用しています：

### 中核テストライブラリ：
```gradle
// JUnit 5 - メインテストフレームワーク
testImplementation 'org.junit.jupiter:junit-jupiter:5.10.1'

// Mockito - モックオブジェクト作成用
testImplementation 'org.mockito:mockito-core:5.7.0'
testImplementation 'org.mockito:mockito-junit-jupiter:5.7.0'

// AssertJ - 流暢なアサーション（標準JUnitアサーションより読みやすい）
testImplementation 'org.assertj:assertj-core:3.24.2'
```

### LocalStack統合：
```gradle
// TestContainers - テスト内でDockerコンテナを管理
testImplementation 'org.testcontainers:junit-jupiter:1.19.3'
testImplementation 'org.testcontainers:localstack:1.19.3'
```

## ユニットテストの概念

### 1. テスト構造（AAAパターン）
良いテストはすべて**Arrange-Act-Assert**パターンに従います：

```java
@Test
void testMethodName() {
    // ARRANGE: テストデータと条件をセットアップ
    String input = "テスト入力";
    
    // ACT: テスト対象メソッドを実行
    String result = methodUnderTest(input);
    
    // ASSERT: 結果を検証
    assertThat(result).isEqualTo("期待される出力");
}
```

### 2. モッキング
**モッキング**は、実際の依存関係をシミュレートする偽のオブジェクトを作成します：

```java
@Mock
private S3Client mockS3Client;  // 偽のS3クライアント

@Test
void testMethod() {
    // モックの動作を設定
    when(mockS3Client.putObject(any(), any()))
        .thenReturn(PutObjectResponse.builder().build());
    
    // テストでモックを使用...
    
    // モックが正しく呼び出されたことを検証
    verify(mockS3Client).putObject(any(), any());
}
```

### 3. テストアノテーション
- `@Test`: メソッドをテストとしてマーク
- `@BeforeEach`: 各テストメソッドの前に実行
- `@DisplayName`: 読みやすいテスト名を提供
- `@ExtendWith`: Mockitoなどの拡張を有効化

## テスト例の解説

### DataTransformerTest.java

このクラスは外部依存関係なしでビジネスロジックをテストします：

#### 例1: 基本変換テスト
```java
@Test
@DisplayName("単一レコードを変換し、行番号とタイムスタンプを追加すべき")
void transformRecords_SingleRecord_AddsRowNumberAndTimestamp() throws Exception {
    // ARRANGE: テストデータ作成
    Map<String, Object> originalData = Map.of("fruit", "apple", "color", "red");
    String json = new ObjectMapper().writeValueAsString(originalData);
    String base64Data = Base64.getEncoder().encodeToString(json.getBytes());
    
    // ACT: 変換実行
    List<Map<String, Object>> result = dataTransformer.transformRecords(List.of(base64Data));
    
    // ASSERT: 結果検証
    assertThat(result).hasSize(1);
    assertThat(result.get(0))
        .containsEntry("fruit", "apple")
        .containsEntry("row_number", 1)
        .containsKey("processed_at");
}
```

**このテストが検証すること:**
- Base64デコードが正しく動作する
- JSON解析が正しく動作する
- 行番号が正しく追加される
- タイムスタンプが正しく追加される

#### 例2: エラーハンドリングテスト
```java
@Test
@DisplayName("無効なBase64データをスキップし、有効なレコードの処理を続行すべき")
void transformRecords_InvalidBase64_SkipsInvalidRecords() {
    // メソッドがプロセス全体をクラッシュさせるのではなく、
    // エラーを適切に処理することをテスト
}
```

### KinesisLambdaHandlerTest.java

このクラスはモックされた依存関係でLambdaハンドラーをテストします：

#### 例: モックを使った統合テスト
```java
@Test
@DisplayName("Kinesisイベントを正常に処理し、S3にアップロードすべき")
void handleRequest_ValidKinesisEvent_ProcessesAndUploadsSuccessfully() {
    // ARRANGE: モックをセットアップ
    when(mockDataTransformer.transformRecords(any())).thenReturn(testData);
    when(mockS3Client.putObject(any(), any())).thenReturn(response);
    
    // ACT: ハンドラー実行
    String result = handler.handleRequest(kinesisEvent, mockContext);
    
    // ASSERT: 結果と相互作用を検証
    assertThat(result).contains("正常に処理されました");
    verify(mockDataTransformer).transformRecords(any());
    verify(mockS3Client).putObject(any(), any());
}
```

**このテストが検証すること:**
- ハンドラーがコンポーネント間を正しく調整する
- KinesisからS3への適切なデータフロー
- エラーメッセージが正しくフォーマットされる
- すべての依存関係が正しいパラメータで呼び出される

## テストの実行

### コマンドライン：
```bash
# 全テスト実行
./gradlew test

# 特定のテストクラス実行
./gradlew test --tests DataTransformerTest

# 特定のテストメソッド実行
./gradlew test --tests "DataTransformerTest.transformRecords_SingleRecord_AddsRowNumberAndTimestamp"

# 詳細出力で実行
./gradlew test --info
```

### LocalStackと一緒に：
```bash
# LocalStack起動（別のターミナルで）
docker-compose up -d

# LocalStackを使用するテスト実行
./gradlew test

# 完了後LocalStack停止
docker-compose down
```

### IDE統合：
ほとんどのIDE（IntelliJ IDEA、Eclipse、VS Code）でテストを直接実行できます：
- テストメソッドを右クリック → 「テスト実行」
- テストメソッド横の緑矢印ボタンを使用
- IDEテストランナーでテスト結果を表示

## ベストプラクティス

### 1. テスト命名
何がテストされているかを説明する記述的な名前を使用：
```java
// 良い例
@Test
void shouldAddRowNumberWhenTransformingSingleRecord()

// 悪い例
@Test
void testTransform()
```

### 2. テストごとに一つのアサーション
各テストを特定の動作の検証に焦点を当てる：
```java
// 良い例 - 一つの特定の動作をテスト
@Test
void shouldAddRowNumber() {
    // 行番号追加のみをテスト
}

@Test
void shouldAddTimestamp() {
    // タイムスタンプ追加のみをテスト
}

// 悪い例 - 複数の動作をテスト
@Test
void shouldTransformRecord() {
    // 行番号とタイムスタンプその他をテスト
}
```

### 3. テストデータビルダーの使用
再利用可能なテストデータ作成メソッドを作成：
```java
// TestDataBuilderクラスの使用
KinesisEvent event = TestDataBuilder.kinesisEvent()
    .withFruitRecord("apple", "red")
    .withFruitRecord("banana", "yellow")
    .build();
```

### 4. エッジケースのテスト
ハッピーパスだけでなく：
- 空の入力
- 無効なデータ
- null値
- 大容量データセット
- エラー状況

### 5. テストの独立性を保つ
各テストが単独で実行できるようにする：
- テスト実行順序に依存しない
- 各テスト後にクリーンアップ
- 状態リセットに`@BeforeEach`を使用

### 6. 外部依存関係をモック
コントロール外のものをモック：
- AWSサービス
- データベース
- ファイルシステム
- ネットワーク呼び出し
- システム時刻（場合によって）

## テスト出力の理解

### 成功したテスト実行：
```
BUILD SUCCESSFUL in 2s
4 actionable tasks: 2 executed, 2 up-to-date

テスト結果:
✓ DataTransformerTest > 単一レコードを変換し、行番号とタイムスタンプを追加すべき
✓ DataTransformerTest > 連続する行番号で複数レコードを変換すべき
✓ KinesisLambdaHandlerTest > Kinesisイベントを正常に処理しS3にアップロードすべき
```

### 失敗したテスト：
```
DataTransformerTest > 単一レコードを変換すべき FAILED
    java.lang.AssertionError: 
    期待値: 1
         実際: 0
        at DataTransformerTest.transformRecords_SingleRecord_AddsRowNumberAndTimestamp(DataTransformerTest.java:45)
```

これが示すこと：
- どのテストが失敗したか
- 期待値と実際の値の比較
- 失敗が発生した正確な行番号

## 結論

ユニットテストは信頼性の高いソフトウェア開発に不可欠です。このプロジェクトのテストは以下を実証しています：

1. **純粋ユニットテスト**: 分離されたビジネスロジックのテスト（DataTransformerTest）
2. **コンポーネントテスト**: コンポーネント連携のテスト（KinesisLambdaHandlerTest）
3. **モッキング**: 外部依存関係のシミュレーション
4. **エラーハンドリング**: 適切な障害処理の確保
5. **テストユーティリティ**: 再利用可能なテストヘルパーの作成

これらのパターンに従うことで、コードの変更に対して確信を与える、保守可能で信頼性の高いテストを作成できます。