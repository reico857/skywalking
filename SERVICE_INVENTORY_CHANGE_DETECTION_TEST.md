# Service Inventory 变化检测测试方案

## 概述
本测试方案针对 SkyWalking 服务库存（Service Inventory）模块在动态服务注册场景下可能出现的重复或丢失问题进行全面的验证。

---

## 一、测试类结构

### 1.1 核心测试类设计

测试类位于 `oap-server/server-core/src/test/java/org/apache/skywalking/oap/server/core/analysis/manual/` 目录下。

#### `ServiceInventoryChangeDetectionTest` - 主测试类
此测试类整合所有测试场景，包含以下子测试用例：

```
ServiceInventoryChangeDetectionTest
├── testServiceRegistrationWithoutDuplication()    // 验证服务注册不重复
├── testServiceInstanceRegistrationWithoutDuplication()  // 验证实例注册不重复
├── testContinuousHeartbeatUpdates()               // 验证连续心跳更新
├── testServiceAndInstanceDynamicLifecycle()       // 验证完整的服务和实例生命周期
└── testMetadataPersistenceOnReRegistration()      // 验证元数据在重新注册时的保留
```

#### `ServiceTrafficTest` - 服务流量测试类（扩展现有）
现有测试类需要扩展，增加以下测试方法：
```
└── testServiceIdGenerationConsistency()  // 验证服务ID生成一致性
```

#### `InstanceTrafficTest` - 实例流量测试类（新建）
新建测试类，包含以下测试方法：
```
InstanceTrafficTest
├── testInstancePingUpdate()            // 验证实例ping更新
├── testInstancePropertiesMerge()       // 验证实例属性合并
└── testInstanceIdGenerationConsistency() // 验证实例ID生成一致性
```

### 1.2 测试依赖关系图

```
ServiceInventoryChangeDetectionTest
├── Uses: ServiceMetaDispatcher
├── Uses: ServiceTrafficDispatcher
├── Uses: InstanceTrafficDispatcher
├── Uses: InstanceUpdateDispatcher
├── Uses: MetricsStreamProcessor (Mock)
└── Uses: In-Memory Storage Mock
```

---

## 二、测试数据构造方式

### 2.1 服务元数据（ServiceMeta）构造

**构造方式：**

```java
// 构造基本服务元数据
ServiceMeta serviceMeta = new ServiceMeta();
serviceMeta.setName("sample-service");
serviceMeta.setLayer(Layer.GENERAL);
serviceMeta.setTimeBucket(TimeBucket.getTimeBucket(System.currentTimeMillis(), DownSampling.Minute));

// 构造带分组的服务元数据
ServiceMeta groupedServiceMeta = new ServiceMeta();
groupedServiceMeta.setName("group-name::service-name");
groupedServiceMeta.setLayer(Layer.GENERAL);
groupedServiceMeta.setTimeBucket(TimeBucket.getTimeBucket(System.currentTimeMillis(), DownSampling.Minute));

// 构造不同层级的服务元数据
ServiceMeta layerServiceMeta = new ServiceMeta();
layerServiceMeta.setName("faas-service");
layerServiceMeta.setLayer(Layer.FAAS);
layerServiceMeta.setTimeBucket(TimeBucket.getTimeBucket(System.currentTimeMillis(), DownSampling.Minute));
```

### 2.2 服务实例更新（ServiceInstanceUpdate）构造

**构造方式：**

```java
// 构造基本实例更新
ServiceInstanceUpdate instanceUpdate = new ServiceInstanceUpdate();
instanceUpdate.setServiceId(IDManager.ServiceID.buildId("sample-service", true));
instanceUpdate.setName("instance-1");
instanceUpdate.setTimeBucket(TimeBucket.getTimeBucket(System.currentTimeMillis(), DownSampling.Minute));

// 构造带属性的实例更新
ServiceInstanceUpdate instanceUpdateWithProps = new ServiceInstanceUpdate();
instanceUpdateWithProps.setServiceId(IDManager.ServiceID.buildId("sample-service", true));
instanceUpdateWithProps.setName("instance-2");
instanceUpdateWithProps.setTimeBucket(TimeBucket.getTimeBucket(System.currentTimeMillis(), DownSampling.Minute));
JsonObject properties = new JsonObject();
properties.addProperty(InstanceTraffic.PropertyUtil.LANGUAGE, "java");
properties.addProperty(InstanceTraffic.PropertyUtil.IPV4S, "192.168.1.1,192.168.1.2");
instanceUpdateWithProps.setProperties(properties);

// 构造动态时间序列数据（模拟连续心跳）
List<ServiceInstanceUpdate> heartbeatSequence = new ArrayList<>();
long baseTime = System.currentTimeMillis();
for (int i = 0; i < 10; i++) {
    ServiceInstanceUpdate heartbeat = new ServiceInstanceUpdate();
    heartbeat.setServiceId(IDManager.ServiceID.buildId("sample-service", true));
    heartbeat.setName("instance-1");
    heartbeat.setTimeBucket(TimeBucket.getTimeBucket(baseTime + i * 60000, DownSampling.Minute));
    heartbeatSequence.add(heartbeat);
}
```

### 2.3 服务和实例生命周期数据构造

**构造完整生命周期场景：**

```java
// 1. 服务首次注册
ServiceMeta initialServiceMeta = new ServiceMeta();
initialServiceMeta.setName("dynamic-service");
initialServiceMeta.setLayer(Layer.GENERAL);
initialServiceMeta.setTimeBucket(TimeBucket.getTimeBucket(startTime, DownSampling.Minute));

// 2. 实例首次注册
ServiceInstanceUpdate initialInstanceUpdate = new ServiceInstanceUpdate();
initialInstanceUpdate.setServiceId(IDManager.ServiceID.buildId("dynamic-service", true));
initialInstanceUpdate.setName("instance-v1");
initialInstanceUpdate.setTimeBucket(TimeBucket.getTimeBucket(startTime + 1000, DownSampling.Minute));
JsonObject initialProps = new JsonObject();
initialProps.addProperty(InstanceTraffic.PropertyUtil.LANGUAGE, "java");
initialInstanceUpdate.setProperties(initialProps);

// 3. 实例更新（添加新属性）
ServiceInstanceUpdate updatedInstanceUpdate = new ServiceInstanceUpdate();
updatedInstanceUpdate.setServiceId(IDManager.ServiceID.buildId("dynamic-service", true));
updatedInstanceUpdate.setName("instance-v1");
updatedInstanceUpdate.setTimeBucket(TimeBucket.getTimeBucket(startTime + 60000, DownSampling.Minute));
JsonObject updateProps = new JsonObject();
updateProps.addProperty(InstanceTraffic.PropertyUtil.IPV4S, "10.0.0.1");
updatedInstanceUpdate.setProperties(updateProps);

// 4. 新实例版本注册
ServiceInstanceUpdate newVersionInstanceUpdate = new ServiceInstanceUpdate();
newVersionInstanceUpdate.setServiceId(IDManager.ServiceID.buildId("dynamic-service", true));
newVersionInstanceUpdate.setName("instance-v2");
newVersionInstanceUpdate.setTimeBucket(TimeBucket.getTimeBucket(startTime + 120000, DownSampling.Minute));
JsonObject newVersionProps = new JsonObject();
newVersionProps.addProperty(InstanceTraffic.PropertyUtil.LANGUAGE, "java");
newVersionProps.addProperty("version", "2.0");
newVersionInstanceUpdate.setProperties(newVersionProps);

// 5. 旧实例持续心跳
List<ServiceInstanceUpdate> oldInstanceHeartbeats = new ArrayList<>();
for (int i = 0; i < 5; i++) {
    ServiceInstanceUpdate heartbeat = new ServiceInstanceUpdate();
    heartbeat.setServiceId(IDManager.ServiceID.buildId("dynamic-service", true));
    heartbeat.setName("instance-v1");
    heartbeat.setTimeBucket(TimeBucket.getTimeBucket(startTime + 180000 + i * 60000, DownSampling.Minute));
    oldInstanceHeartbeats.add(heartbeat);
}
```

---

## 三、验证逻辑设计

### 3.1 服务注册验证逻辑

**验证点 1：服务 ID 生成一致性**
```java
@Test
public void testServiceIdGenerationConsistency() {
    ServiceTraffic traffic1 = new ServiceTraffic();
    traffic1.setName("consistent-service");
    traffic1.setLayer(Layer.GENERAL);
    String id1 = traffic1.id0().get().toString();
    
    ServiceTraffic traffic2 = new ServiceTraffic();
    traffic2.setName("consistent-service");
    traffic2.setLayer(Layer.GENERAL);
    String id2 = traffic2.id0().get().toString();
    
    // 验证：相同的服务名称和层级应生成相同的 ID
    assertEquals(id1, id2);
}
```

**验证点 2：服务不重复创建**
```java
@Test
public void testServiceRegistrationWithoutDuplication() {
    // 设置 Mock 存储
    InMemoryMetricsStorage storage = new InMemoryMetricsStorage();
    MetricsStreamProcessor.getInstance().setStorage(storage);
    
    // 多次发送相同的服务元数据
    ServiceMeta serviceMeta = createTestServiceMeta("test-service");
    for (int i = 0; i < 5; i++) {
        serviceMetaDispatcher.dispatch(serviceMeta);
    }
    
    // 验证：存储中只有一个服务记录
    assertEquals(1, storage.countByIndex(ServiceTraffic.INDEX_NAME));
    
    // 验证：服务的基本信息正确
    ServiceTraffic storedTraffic = (ServiceTraffic) storage.getFirst(ServiceTraffic.INDEX_NAME);
    assertEquals("test-service", storedTraffic.getName());
}
```

### 3.2 服务实例注册验证逻辑

**验证点 1：实例 ID 生成一致性**
```java
@Test
public void testInstanceIdGenerationConsistency() {
    String serviceId = IDManager.ServiceID.buildId("test-service", true);
    
    InstanceTraffic traffic1 = new InstanceTraffic();
    traffic1.setServiceId(serviceId);
    traffic1.setName("instance-1");
    String id1 = traffic1.id0().get().toString();
    
    InstanceTraffic traffic2 = new InstanceTraffic();
    traffic2.setServiceId(serviceId);
    traffic2.setName("instance-1");
    String id2 = traffic2.id0().get().toString();
    
    // 验证：相同的服务 ID 和实例名称应生成相同的实例 ID
    assertEquals(id1, id2);
}
```

**验证点 2：实例不重复创建**
```java
@Test
public void testServiceInstanceRegistrationWithoutDuplication() {
    InMemoryMetricsStorage storage = new InMemoryMetricsStorage();
    MetricsStreamProcessor.getInstance().setStorage(storage);
    
    // 多次发送相同的实例更新
    ServiceInstanceUpdate instanceUpdate = createTestInstanceUpdate("test-service", "instance-1");
    for (int i = 0; i < 5; i++) {
        instanceUpdateDispatcher.dispatch(instanceUpdate);
    }
    
    // 验证：存储中只有一个实例记录
    assertEquals(1, storage.countByIndex(InstanceTraffic.INDEX_NAME));
}
```

### 3.3 心跳更新验证逻辑

**验证点 1：最后 ping 时间正确更新**
```java
@Test
public void testContinuousHeartbeatUpdates() {
    InMemoryMetricsStorage storage = new InMemoryMetricsStorage();
    MetricsStreamProcessor.getInstance().setStorage(storage);
    
    long baseTime = System.currentTimeMillis();
    
    // 发送多个心跳
    List<Long> expectedPingTimes = new ArrayList<>();
    for (int i = 0; i < 10; i++) {
        ServiceInstanceUpdate heartbeat = createTestInstanceUpdate("test-service", "heartbeat-instance");
        long timeBucket = TimeBucket.getTimeBucket(baseTime + i * 60000, DownSampling.Minute);
        heartbeat.setTimeBucket(timeBucket);
        expectedPingTimes.add(timeBucket);
        instanceUpdateDispatcher.dispatch(heartbeat);
    }
    
    // 验证：最后一个 ping 时间是最新的
    InstanceTraffic storedInstance = (InstanceTraffic) storage.getFirst(InstanceTraffic.INDEX_NAME);
    assertEquals(expectedPingTimes.get(expectedPingTimes.size() - 1).longValue(), storedInstance.getLastPingTimestamp());
}
```

### 3.4 元数据合并验证逻辑

**验证点：实例属性正确合并**
```java
@Test
public void testMetadataPersistenceOnReRegistration() {
    InMemoryMetricsStorage storage = new InMemoryMetricsStorage();
    MetricsStreamProcessor.getInstance().setStorage(storage);
    
    // 第一次注册：设置语言属性
    ServiceInstanceUpdate firstUpdate = createTestInstanceUpdate("test-service", "merge-instance");
    JsonObject firstProps = new JsonObject();
    firstProps.addProperty(InstanceTraffic.PropertyUtil.LANGUAGE, "java");
    firstUpdate.setProperties(firstProps);
    instanceUpdateDispatcher.dispatch(firstUpdate);
    
    // 第二次注册：设置 IP 属性
    ServiceInstanceUpdate secondUpdate = createTestInstanceUpdate("test-service", "merge-instance");
    JsonObject secondProps = new JsonObject();
    secondProps.addProperty(InstanceTraffic.PropertyUtil.IPV4S, "10.0.0.1");
    secondUpdate.setProperties(secondProps);
    instanceUpdateDispatcher.dispatch(secondUpdate);
    
    // 验证：两个属性都存在
    InstanceTraffic storedInstance = (InstanceTraffic) storage.getFirst(InstanceTraffic.INDEX_NAME);
    JsonObject storedProps = storedInstance.getProperties();
    
    assertNotNull(storedProps);
    assertEquals("java", storedProps.get(InstanceTraffic.PropertyUtil.LANGUAGE).getAsString());
    assertEquals("10.0.0.1", storedProps.get(InstanceTraffic.PropertyUtil.IPV4S).getAsString());
}
```

### 3.5 完整生命周期验证逻辑

**验证：服务和实例的完整生命周期**
```java
@Test
public void testServiceAndInstanceDynamicLifecycle() {
    InMemoryMetricsStorage storage = new InMemoryMetricsStorage();
    MetricsStreamProcessor.getInstance().setStorage(storage);
    
    long startTime = System.currentTimeMillis();
    
    // 1. 服务首次注册
    ServiceMeta serviceMeta = createTestServiceMeta("lifecycle-service");
    serviceMeta.setTimeBucket(TimeBucket.getTimeBucket(startTime, DownSampling.Minute));
    serviceMetaDispatcher.dispatch(serviceMeta);
    
    // 2. 实例 v1 首次注册
    ServiceInstanceUpdate v1Instance = createTestInstanceUpdate("lifecycle-service", "instance-v1");
    JsonObject v1Props = new JsonObject();
    v1Props.addProperty(InstanceTraffic.PropertyUtil.LANGUAGE, "java");
    v1Props.addProperty("version", "1.0");
    v1Instance.setProperties(v1Props);
    v1Instance.setTimeBucket(TimeBucket.getTimeBucket(startTime + 1000, DownSampling.Minute));
    instanceUpdateDispatcher.dispatch(v1Instance);
    
    // 3. 实例 v1 更新
    ServiceInstanceUpdate v1Update = createTestInstanceUpdate("lifecycle-service", "instance-v1");
    JsonObject v1UpdateProps = new JsonObject();
    v1UpdateProps.addProperty(InstanceTraffic.PropertyUtil.IPV4S, "10.0.0.1");
    v1Update.setProperties(v1UpdateProps);
    v1Update.setTimeBucket(TimeBucket.getTimeBucket(startTime + 60000, DownSampling.Minute));
    instanceUpdateDispatcher.dispatch(v1Update);
    
    // 4. 实例 v2 注册
    ServiceInstanceUpdate v2Instance = createTestInstanceUpdate("lifecycle-service", "instance-v2");
    JsonObject v2Props = new JsonObject();
    v2Props.addProperty(InstanceTraffic.PropertyUtil.LANGUAGE, "java");
    v2Props.addProperty("version", "2.0");
    v2Instance.setProperties(v2Props);
    v2Instance.setTimeBucket(TimeBucket.getTimeBucket(startTime + 120000, DownSampling.Minute));
    instanceUpdateDispatcher.dispatch(v2Instance);
    
    // 验证：服务存在
    assertEquals(1, storage.countByIndex(ServiceTraffic.INDEX_NAME));
    
    // 验证：两个实例存在
    assertEquals(2, storage.countByIndex(InstanceTraffic.INDEX_NAME));
    
    // 验证：实例 v1 的属性已合并
    InstanceTraffic v1Traffic = storage.getInstanceTraffic("lifecycle-service", "instance-v1");
    JsonObject v1StoredProps = v1Traffic.getProperties();
    assertEquals("java", v1StoredProps.get(InstanceTraffic.PropertyUtil.LANGUAGE).getAsString());
    assertEquals("1.0", v1StoredProps.get("version").getAsString());
    assertEquals("10.0.0.1", v1StoredProps.get(InstanceTraffic.PropertyUtil.IPV4S).getAsString());
}
```

---

## 四、Mock 组件设计

### 4.1 内存存储 Mock

```java
public class InMemoryMetricsStorage {
    private Map<String, List<Metrics>> storage = new ConcurrentHashMap<>();
    
    public void put(String indexName, Metrics metrics) {
        storage.computeIfAbsent(indexName, k -> new ArrayList<>());
        
        // 检查是否已存在相同 ID 的记录
        List<Metrics> list = storage.get(indexName);
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id0().equals(metrics.id0())) {
                // 合并而不是替换
                list.get(i).combine(metrics);
                return;
            }
        }
        
        list.add(metrics);
    }
    
    public Metrics getFirst(String indexName) {
        return storage.getOrDefault(indexName, Collections.emptyList())
                      .stream()
                      .findFirst()
                      .orElse(null);
    }
    
    public int countByIndex(String indexName) {
        return storage.getOrDefault(indexName, Collections.emptyList()).size();
    }
    
    public InstanceTraffic getInstanceTraffic(String serviceName, String instanceName) {
        String serviceId = IDManager.ServiceID.buildId(serviceName, true);
        return storage.getOrDefault(InstanceTraffic.INDEX_NAME, Collections.emptyList())
                      .stream()
                      .map(m -> (InstanceTraffic) m)
                      .filter(it -> it.getServiceId().equals(serviceId) && it.getName().equals(instanceName))
                      .findFirst()
                      .orElse(null);
    }
}
```

### 4.2 MetricsStreamProcessor Mock

```java
public class MockMetricsStreamProcessor extends MetricsStreamProcessor {
    private InMemoryMetricsStorage storage;
    
    public MockMetricsStreamProcessor(InMemoryMetricsStorage storage) {
        this.storage = storage;
    }
    
    @Override
    public void in(Metrics metrics) {
        storage.put(metrics.getClass().getAnnotation(Stream.class).name(), metrics);
    }
}
```

---

## 五、测试执行流程

1. **初始化阶段**：创建测试类，设置 Mock 组件
2. **准备测试数据**：按照上述构造方式准备测试数据
3. **执行测试场景**：按照预定义的测试流程发送数据
4. **执行验证**：按照验证逻辑检查结果
5. **清理阶段**：清理 Mock 数据，重置状态

---

## 六、预期测试覆盖

| 测试点 | 覆盖功能 |
|--------|----------|
| 服务 ID 生成一致性 | `ServiceTraffic.id0()` |
| 服务不重复创建 | `ServiceMetaDispatcher` + `MetricsStreamProcessor` |
| 实例 ID 生成一致性 | `InstanceTraffic.id0()` |
| 实例不重复创建 | `InstanceTrafficDispatcher`/`InstanceUpdateDispatcher` + `MetricsStreamProcessor` |
| 最后 ping 时间更新 | `InstanceTraffic.combine()` |
| 实例属性合并 | `InstanceTraffic.combine()` 中的属性合并逻辑 |
| 完整生命周期 | 完整的服务注册 - 实例注册 - 更新 - 扩展流程 |

---

## 七、关键注意事项

1. **时间桶一致性**：确保测试中使用的时间桶（TimeBucket）构造方式与生产环境一致
2. **ID 生成算法**：确保理解 `IDManager` 中的服务 ID 和实例 ID 生成算法
3. **分层服务**：注意不同 `Layer` 的服务应被视为不同的服务
4. **属性合并**：确认属性合并是累加而非覆盖
5. **分组服务**：确认带分组名称的服务（格式 `group::service`）处理正确

---

## 八、扩展测试建议

1. **性能测试**：在大量并发注册场景下测试性能和正确性
2. **分布式测试**：在多 OAP 节点场景下测试服务库存的一致性
3. **持久化测试**：结合实际存储插件（如 ElasticSearch、BanyanDB）进行测试
4. **边界情况测试**：测试极端服务名称、实例名称、属性值等边界情况
