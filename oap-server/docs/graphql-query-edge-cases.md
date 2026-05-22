# SkyWalking OAP GraphQL 查询不一致问题 - Edge Cases 清单

本文档列出了在 SkyWalking OAP GraphQL 查询层需要覆盖的关键 edge cases，这些场景可能导致 UI 与后端查询结果不一致。

---

## Edge Case 1: startTime == endTime（零时间窗口查询）

### 场景描述
当查询的 `startTime` 和 `endTime` 相等时，时间窗口为零。这通常发生在：
- UI 快速刷新时时间范围未正确计算
- 用户手动输入相同的时间点
- 自动化脚本边界条件

### 影响范围
- **Trace Query**: 可能返回空结果，即使该时间点有 trace 数据
- **Metrics Query**: time bucket 计算可能返回空或单个 bucket
- **Topology Query**: 关系数据可能无法正确聚合

### 预期行为
```java
Duration duration = new Duration();
duration.setStart("2026-05-20 1200");
duration.setEnd("2026-05-20 1200");
duration.setStep(Step.MINUTE);

// Trace: 应该返回该时间点的所有 trace
// Metrics: 应该返回该 bucket 的指标值
// Topology: 应该返回该时间点的服务关系
```

### 测试验证点
1. `queryBasicTraces` 在零窗口下不应抛异常
2. `readMetricsValues` 应返回对应 bucket 的数据
3. `getGlobalTopology` 应返回稳定的空拓扑或有效拓扑

---

## Edge Case 2: 查询时间范围跨多个 bucket

### 场景描述
查询时间范围跨越多个 time bucket（如跨天、跨小时），storage 层可能：
- 部分 bucket 有数据，部分没有
- 不同 bucket 的数据结构不一致
- bucket 边界处的数据归属不明确

### 影响范围
- **Metrics Query**: 时间序列数据可能出现断层
- **Trace Query**: 跨天的 trace 可能只返回部分 segment
- **Topology Query**: 跨时间窗口的关系可能重复或丢失

### 预期行为
```java
Duration duration = new Duration();
duration.setStart("2026-05-20 2350");
duration.setEnd("2026-05-21 0010");
duration.setStep(Step.MINUTE);

// 应该正确聚合 20 日和 21 日两个 bucket 的数据
```

### 测试验证点
1. `readMetricsValues` 返回的 values 数量应等于 bucket 数量
2. 跨天 trace 的 segment 应完整返回
3. topology 不应出现重复的 node 或 call

---

## Edge Case 3: Storage 返回 null 而非 empty list

### 场景描述
某些 storage 实现在无数据时返回 `null` 而非 `Collections.emptyList()`，这可能导致：
- NPE 在 GraphQL resolver 层
- UI 收到 `null` 而非 `[]`
- 前端渲染异常

### 影响范围
- **所有 Query 类型**: 统一的数据结构稳定性问题

### 预期行为
```java
// Storage 层可能返回 null
List<SegmentRecord> records = traceQueryDAO.queryByTraceId("non-existent-trace", null);
// records == null

// GraphQL 层应处理为 empty list
Trace trace = queryTrace("non-existent-trace", null);
// trace.getSpans() 应该是 empty list，不是 null
```

### 测试验证点
1. `queryTrace` 在 storage 返回 null 时不抛 NPE
2. `readMetricsValues` 返回的 MetricsValues 对象不为 null
3. `getGlobalTopology` 返回的 Topology 对象结构完整

---

## Edge Case 4: Trace 存在但 endpoint 被过滤掉

### 场景描述
Trace 数据存在于 storage 中，但由于以下原因 endpoint 信息丢失：
- endpoint 名称被过滤或脱敏
- endpoint 不在查询的服务范围内
- endpoint 索引未正确建立

### 影响范围
- **Trace Query**: trace 列表显示但详情不完整
- **Topology Query**: endpoint 依赖关系缺失

### 预期行为
```java
// Trace 存在，但 endpoint 过滤后为空
TraceQueryCondition condition = new TraceQueryCondition();
condition.setServiceId("service-1");
condition.setEndpointId("filtered-endpoint");

TraceBrief result = queryBasicTraces(condition);
// result.getTraces() 应该为空或 trace 中 endpoint 字段为空
```

### 测试验证点
1. 按 endpoint 过滤时，不匹配的 trace 不应返回
2. trace 详情中 endpoint 字段缺失时结构仍稳定
3. topology 中不存在的 endpoint 不应出现在结果中

---

## Edge Case 5: Service Instance 已删除但 metrics 仍存在

### 场景描述
Service instance 已被删除（下线、重启等），但其历史 metrics 数据仍存在于 storage 中。这导致：
- Metrics 查询返回已删除 instance 的数据
- UI 显示不存在的 instance
- 数据一致性问题

### 影响范围
- **Metrics Query**: 返回孤立 metrics 数据
- **Topology Query**: 显示已删除的 instance 关系

### 预期行为
```java
// Instance 已删除，但 metrics 仍存在
MetricsCondition condition = buildMetricsConditionForInstance(
    "service_instance_jvm_cpu", 
    "service-1", 
    "deleted-instance-1"
);

MetricsValues result = readMetricsValues(condition, duration);
// 应该返回数据（历史数据有效），但 UI 应标记 instance 为已删除
```

### 测试验证点
1. 查询已删除 instance 的 metrics 应返回历史数据
2. metadata 查询应不返回已删除的 instance
3. topology 中已删除 instance 的关系应正确标记

---

## Edge Case 6: 延迟返回 / Out-of-order 数据

### 场景描述
由于网络延迟、storage 写入延迟等原因，数据可能：
- 晚于预期时间到达 storage
- 时间戳乱序（后发生的事件先写入）
- 查询时数据尚未完全写入

### 影响范围
- **所有 Query 类型**: 数据完整性问题
- **Metrics Query**: 时间序列不连续
- **Trace Query**: trace 片段缺失

### 预期行为
```java
// 模拟延迟数据
mockDAO.setQueryDelayMs(500);
mockDAO.setSimulateOutOfOrderData(true);

// 查询应能处理延迟和乱序数据
TraceBrief result = queryBasicTraces(condition);
// 即使有延迟，结果应一致
```

### 测试验证点
1. 查询在数据延迟到达时不应返回部分结果
2. 时间序列 metrics 应按时间顺序返回
3. trace 的 span 排序应正确（不受写入顺序影响）

---

## Edge Case 7: 部分字段缺失（模拟不完整索引）

### 场景描述
Storage 索引不完整或数据损坏导致部分字段缺失：
- SegmentRecord 的 `dataBinary` 为空
- Metrics 的 `entityId` 缺失
- Topology relation 的 `componentId` 为 0

### 影响范围
- **Trace Query**: trace 详情无法解析
- **Metrics Query**: 指标值无法关联到实体
- **Topology Query**: 节点类型无法识别

### 预期行为
```java
// 模拟部分字段缺失
mockDAO.setSimulatePartialFields(true);

// 查询应优雅处理缺失字段
Trace trace = queryTrace("trace-with-partial-data", null);
// trace.getSpans() 应包含可解析的 span，缺失字段应有默认值
```

### 测试验证点
1. 缺失 `dataBinary` 的 segment 不应导致查询失败
2. 缺失 `entityId` 的 metrics 应被过滤或使用默认值
3. 缺失 `componentId` 的 topology node 类型应为空字符串

---

## Edge Case 8: 多指标组合查询一致性

### 场景描述
同时查询多个指标（CPU、Memory、JVM）时，不同指标的：
- 时间 bucket 对齐不一致
- 数据点数量不同
- 空值标记不一致

### 影响范围
- **Metrics Query**: 多指标图表显示不一致

### 预期行为
```java
// 查询多个指标
MetricsValues cpuValues = readMetricsValues(cpuCondition, duration);
MetricsValues memoryValues = readMetricsValues(memoryCondition, duration);
MetricsValues jvmValues = readMetricsValues(jvmCondition, duration);

// 所有指标的 values 数量应一致（对齐到相同 bucket）
assertThat(cpuValues.getValues().getValues().size())
    .isEqualTo(memoryValues.getValues().getValues().size());
```

### 测试验证点
1. 多指标查询返回的 values 数量应一致
2. 空值标记（`emptyValue`）在各指标中含义一致
3. 时间点对齐正确

---

## Edge Case 9: 短时间窗口 Topology 丢 Edge

### 场景描述
在很短的时间窗口内（如 1-5 分钟），服务关系可能：
- 尚未被聚合到 storage
- 聚合周期未完成
- 数据正在写入中

### 影响范围
- **Topology Query**: 服务关系不完整

### 预期行为
```java
Duration shortDuration = new Duration();
shortDuration.setStart("2026-05-20 1200");
shortDuration.setEnd("2026-05-20 1205");
shortDuration.setStep(Step.MINUTE);

Topology topology = getGlobalTopology(shortDuration, null);
// 即使时间短，拓扑结构应稳定（可能为空，但不应崩溃）
```

### 测试验证点
1. 短时间窗口查询不应抛异常
2. 返回的拓扑结构完整（nodes 和 calls 不为 null）
3. 无数据时返回空拓扑而非 null

---

## Edge Case 10: Trace 按 Service/Endpoint 过滤正确性

### 场景描述
使用 serviceId、serviceInstanceId、endpointId 组合过滤时：
- 单个条件过滤正确
- 多个条件组合过滤逻辑正确（AND vs OR）
- 空条件返回所有数据

### 影响范围
- **Trace Query**: 过滤结果不准确

### 预期行为
```java
// 仅按 service 过滤
TraceQueryCondition condition1 = new TraceQueryCondition();
condition1.setServiceId("service-1");

// 按 service + endpoint 过滤
TraceQueryCondition condition2 = new TraceQueryCondition();
condition2.setServiceId("service-1");
condition2.setEndpointId("endpoint-1");

// condition2 的结果应该是 condition1 的子集
```

### 测试验证点
1. 单条件过滤返回正确结果
2. 多条件组合过滤是 AND 逻辑
3. 无条件（null）返回所有数据

---

## 测试覆盖矩阵

| Edge Case | Trace Query | Metrics Query | Topology Query | Mock Storage |
|-----------|-------------|---------------|----------------|--------------|
| 1. startTime == endTime | ✓ | ✓ | ✓ | ✓ |
| 2. 跨多个 bucket | ✓ | ✓ | ✓ | ✓ |
| 3. Storage 返回 null | ✓ | ✓ | ✓ | ✓ |
| 4. Endpoint 被过滤 | ✓ | - | ✓ | ✓ |
| 5. Instance 已删除 | - | ✓ | ✓ | ✓ |
| 6. 延迟/乱序数据 | ✓ | ✓ | ✓ | ✓ |
| 7. 部分字段缺失 | ✓ | ✓ | ✓ | ✓ |
| 8. 多指标一致性 | - | ✓ | - | ✓ |
| 9. 短时间窗口丢 edge | - | - | ✓ | ✓ |
| 10. 过滤正确性 | ✓ | - | - | ✓ |

---

## Mock Storage 使用示例

```java
// 创建 mock DAO
MockTraceQueryDAO mockTraceDAO = new MockTraceQueryDAO();

// 场景 1: 正常数据
mockTraceDAO.setTraceData("trace-1", buildNormalSegmentRecords());

// 场景 2: 空列表
mockTraceDAO.setSimulateEmptyList(true);

// 场景 3: 返回 null
mockTraceDAO.setSimulateNullReturn(true);

// 场景 4: 部分字段缺失
mockTraceDAO.setSimulatePartialFields(true);

// 场景 5: 延迟数据
mockTraceDAO.setQueryDelayMs(500);

// 注入到测试
when(serviceHolder.getService(ITraceQueryDAO.class)).thenReturn(mockTraceDAO);
```
