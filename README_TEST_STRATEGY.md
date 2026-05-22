# SkyWalking Trace Segment 并发写入一致性测试

## 概述

本项目为 SkyWalking OAP 的 trace segment 处理逻辑设计了全面的单元测试和集成测试，重点验证在高并发场景下的数据一致性、完整性和顺序正确性。

## 测试策略

### 1. 数据模型
- **Span**: 表示单个操作，包含 spanId、parentSpanId、操作名称、时间戳和标签
- **TraceSegment**: 表示单个服务实例中的一段追踪，包含 traceId、segmentId、服务信息和多个 Span
- **Mock 组件**: 完全使用模拟实现，不依赖真实的 SkyWalking 代码或外部存储

### 2. 核心组件
- **TraceSegmentQueue**: 使用 ArrayBlockingQueue 实现的线程安全队列
- **TraceSegmentConsumer**: 多线程消费者，从队列中取出 segment 并写入存储
- **MockTraceStorage**: 内存存储实现，使用 ConcurrentHashMap 保证线程安全

## 测试用例设计

### 测试类 1: TraceSegmentConcurrentConsistencyTest

#### 1. testConcurrentSegmentWriting_NoDataLoss
**目标**: 验证在高并发写入场景下没有数据丢失

**测试步骤**:
1. 生成 1000 个测试 segments，分布在 100 个 trace 中
2. 使用 8 个生产者线程并发写入队列
3. 使用 4 个消费者线程从队列中读取并写入存储
4. 验证所有 segment 都被正确处理

**关键断言**:
- 生产数量 = 1000
- 存储写入数量 = 1000
- 错误数量 = 0
- 每个 trace 都有完整的 segment

#### 2. testSpanOrderConsistency
**目标**: 验证 span 在 segment 中的顺序保持一致

**测试步骤**:
1. 生成包含有序 span 的测试 segments
2. 并发写入和读取
3. 验证存储后的 span 顺序与原始顺序一致

**关键断言**:
- 每个 span 的 spanId、parentSpanId、操作名称、时间戳完全匹配
- span 的时间顺序保持正确

#### 3. testQueueUnderHighPressure
**目标**: 验证队列在高压力下的行为

**测试步骤**:
1. 使用容量较小的队列（100）
2. 快速生产 segments 以填满队列
3. 验证系统能够正确处理队列满的情况

### 测试类 2: TraceSegmentAdvancedConcurrentTest

#### 1. testHighVolumeConcurrentWriting
**目标**: 更大规模的并发测试（2000 segments）

#### 2. testLargeSegmentWithManySpans
**目标**: 测试包含大量 span 的单个 segment 的处理

#### 3. testNestedTraceStructure
**目标**: 测试嵌套的 trace 结构

#### 4. testBurstyTrafficPattern
**目标**: 模拟突发流量模式（多波次写入）

## Mock 策略说明

### 1. 队列 Mock
- 使用 `ArrayBlockingQueue` 作为底层实现，模拟真实的队列行为
- 实现了线程安全的 offer/take 操作
- 支持停止和清空操作

### 2. 存储 Mock
- 使用 `ConcurrentHashMap` 实现线程安全的内存存储
- 按 traceId 分组存储 segments
- 统计写入数量和错误数量
- 支持完整的查询操作

### 3. 消费者 Mock
- 使用 `ExecutorService` 管理多线程消费
- 实现优雅停止机制
- 统计处理数量

## 关键断言点

### 1. 数据不丢失断言
```java
assertThat(storage.getTotalWriteCount()).isEqualTo(expectedCount);
assertThat(storage.getErrorCount()).isEqualTo(0);
```

### 2. Trace 完整性断言
```java
assertThat(storedSegments.size()).isEqualTo(expectedSegments);
assertThat(segmentIds.size()).isEqualTo(expectedSegments); // 无重复
```

### 3. Span 顺序断言
```java
// 验证父子关系
assertThat(spanById.containsKey(span.getParentSpanId())).isTrue();

// 验证时间戳顺序
assertThat(span.getStartTime()).isGreaterThanOrEqualTo(previousEndTime);
assertThat(span.getEndTime()).isGreaterThanOrEqualTo(span.getStartTime());
```

### 4. Span 完整性断言
```java
assertThat(storedSpan.getSpanId()).isEqualTo(originalSpan.getSpanId());
assertThat(storedSpan.getParentSpanId()).isEqualTo(originalSpan.getParentSpanId());
assertThat(storedSpan.getOperationName()).isEqualTo(originalSpan.getOperationName());
assertThat(storedSpan.getStartTime()).isEqualTo(originalSpan.getStartTime());
assertThat(storedSpan.getEndTime()).isEqualTo(originalSpan.getEndTime());
```

## 如何运行测试

### 前置条件
- JDK 11+
- Maven 3.6+

### 运行命令
```bash
# 编译项目
mvn clean compile

# 运行所有测试
mvn test

# 运行特定测试类
mvn test -Dtest=TraceSegmentConcurrentConsistencyTest

# 运行特定测试方法
mvn test -Dtest=TraceSegmentConcurrentConsistencyTest#testConcurrentSegmentWriting_NoDataLoss
```

## 测试覆盖的场景

1. ✅ 基础并发写入（1000 segments）
2. ✅ 高容量并发写入（2000 segments）
3. ✅ Span 顺序保持
4. ✅ Trace 完整性
5. ✅ 大 segment 处理（100+ spans）
6. ✅ 嵌套 trace 结构
7. ✅ 突发流量模式
8. ✅ 队列高压力处理
9. ✅ 多生产者/多消费者模式

## 扩展建议

1. **集成真实 SkyWalking 代码**: 可以将 Mock 组件替换为真实的 SkyWalking 实现进行集成测试
2. **更多存储后端**: 可以添加对 Elasticsearch、BanyanDB 等真实存储的支持
3. **性能测试**: 添加性能基准测试，测量吞吐量和延迟
4. **故障注入**: 测试在网络错误、存储失败等异常情况下的行为
5. **分布式测试**: 在多节点环境下测试分布式一致性

## 项目结构

```
/app
├── pom.xml
├── README_TEST_STRATEGY.md
└── src/
    └── test/
        ├── java/
        │   └── org/
        │       └── apache/
        │           └── skywalking/
        │               └── oap/
        │                   └── server/
        │                       └── core/
        │                           └── trace/
        │                               ├── Span.java
        │                               ├── TraceSegment.java
        │                               ├── TraceSegmentQueue.java
        │                               ├── MockTraceStorage.java
        │                               ├── TraceSegmentConsumer.java
        │                               ├── TraceConsistencyValidator.java
        │                               ├── TraceTestDataGenerator.java
        │                               ├── TraceSegmentConcurrentConsistencyTest.java
        │                               └── TraceSegmentAdvancedConcurrentTest.java
        └── resources/
            └── logback-test.xml
```
