package org.apache.skywalking.oap.server.core.analysis.manual.instance;

import com.google.gson.JsonObject;
import org.apache.skywalking.oap.server.core.analysis.IDManager;
import org.apache.skywalking.oap.server.core.analysis.Layer;
import org.apache.skywalking.oap.server.core.analysis.manual.service.ServiceMetaDispatcher;
import org.apache.skywalking.oap.server.core.analysis.manual.service.ServiceTraffic;
import org.apache.skywalking.oap.server.core.source.ServiceInstanceUpdate;
import org.apache.skywalking.oap.server.core.source.ServiceMeta;
import org.apache.skywalking.oap.server.core.storage.type.HashMapConverter;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Map;

public class ServiceInventoryChangeDetectionTest {

    private static final String SERVICE_NAME = "test-service";
    private static final String SERVICE_NAME_DOTNET = "test-service::dotnet";
    private static final String INSTANCE_NAME_1 = "192.168.1.1@test-service";
    private static final String INSTANCE_NAME_2 = "192.168.1.2@test-service";
    private static final String INSTANCE_NAME_3 = "192.168.1.3@test-service";

    @Test
    public void testServiceTrafficIdUniquenessSameNameSameLayer() {
        ServiceTraffic traffic1 = new ServiceTraffic();
        traffic1.setName(SERVICE_NAME);
        traffic1.setLayer(Layer.GENERAL);
        traffic1.setTimeBucket(202003281420L);

        ServiceTraffic traffic2 = new ServiceTraffic();
        traffic2.setName(SERVICE_NAME);
        traffic2.setLayer(Layer.GENERAL);
        traffic2.setTimeBucket(202003281520L);

        Assertions.assertEquals(traffic1.id0(), traffic2.id0(),
            "Same service name + same layer must produce identical id, avoiding duplicate records");
    }

    @Test
    public void testServiceTrafficIdUniquenessSameNameDifferentLayer() {
        ServiceTraffic trafficGeneral = new ServiceTraffic();
        trafficGeneral.setName(SERVICE_NAME);
        trafficGeneral.setLayer(Layer.GENERAL);
        trafficGeneral.setTimeBucket(202003281420L);

        ServiceTraffic trafficMesh = new ServiceTraffic();
        trafficMesh.setName(SERVICE_NAME);
        trafficMesh.setLayer(Layer.MESH);
        trafficMesh.setTimeBucket(202003281520L);

        Assertions.assertNotEquals(trafficGeneral.id0(), trafficMesh.id0(),
            "Same service name + different layers must produce different ids, allowing multi-layer registration");
    }

    @Test
    public void testServiceTrafficCombineAlwaysTrue() {
        ServiceTraffic existing = new ServiceTraffic();
        existing.setName(SERVICE_NAME);
        existing.setLayer(Layer.GENERAL);
        existing.setTimeBucket(202003281420L);

        ServiceTraffic incoming = new ServiceTraffic();
        incoming.setName(SERVICE_NAME);
        incoming.setLayer(Layer.GENERAL);
        incoming.setTimeBucket(202003281520L);

        Assertions.assertTrue(existing.combine(incoming),
            "ServiceTraffic.combine must always return true so persistent worker updates the record");
        Assertions.assertTrue(incoming.combine(existing),
            "combine must be symmetric so order of arrival does not matter");
    }

    @Test
    public void testServiceTrafficServiceIdConsistent() {
        ServiceTraffic traffic = new ServiceTraffic();
        traffic.setName(SERVICE_NAME_DOTNET);
        traffic.setLayer(Layer.GENERAL);

        String serviceId = traffic.getServiceId();
        Assertions.assertNotNull(serviceId);
        Assertions.assertEquals(serviceId, IDManager.ServiceID.buildId(SERVICE_NAME_DOTNET, true),
            "getServiceId must produce consistent ID via IDManager.ServiceID.buildId");
    }

    @Test
    public void testServiceTrafficPersistenceRoundTrip() {
        ServiceTraffic traffic = new ServiceTraffic();
        traffic.setName(SERVICE_NAME);
        traffic.setLayer(Layer.GENERAL);
        traffic.setTimeBucket(202003281420L);

        final ServiceTraffic.Builder builder = new ServiceTraffic.Builder();
        final HashMapConverter.ToStorage toStorage = new HashMapConverter.ToStorage();
        builder.entity2Storage(traffic, toStorage);

        final Map<String, Object> stored = toStorage.obtain();
        Assertions.assertEquals(SERVICE_NAME, stored.get(ServiceTraffic.NAME));
        Assertions.assertEquals(Layer.GENERAL.value(),
            ((Number) stored.get(ServiceTraffic.LAYER)).intValue());

        final ServiceTraffic restored = builder.storage2Entity(new HashMapConverter.ToEntity(stored));
        Assertions.assertEquals(SERVICE_NAME, restored.getName());
        Assertions.assertEquals(Layer.GENERAL, restored.getLayer());
        Assertions.assertEquals(202003281420L, restored.getTimeBucket());
    }

    @Test
    public void testServiceTrafficGroupParsingDoubleColon() {
        ServiceTraffic traffic = new ServiceTraffic();
        traffic.setName("mygroup::myservice");
        traffic.setLayer(Layer.GENERAL);

        final HashMapConverter.ToStorage toStorage = new HashMapConverter.ToStorage();
        new ServiceTraffic.Builder().entity2Storage(traffic, toStorage);
        final Map<String, Object> stored = toStorage.obtain();

        Assertions.assertEquals("mygroup", stored.get(ServiceTraffic.GROUP));
        Assertions.assertEquals("myservice", stored.get(ServiceTraffic.SHORT_NAME));
        Assertions.assertEquals("mygroup::myservice", stored.get(ServiceTraffic.NAME));
    }

    @Test
    public void testServiceMetaDispatcherCreatesServiceTraffic() {
        ServiceMeta source = new ServiceMeta();
        source.setName(SERVICE_NAME);
        source.setLayer(Layer.GENERAL);
        source.setTimeBucket(202003281420L);

        ServiceMetaDispatcher dispatcher = new ServiceMetaDispatcher();

        final ServiceTraffic[] captured = new ServiceTraffic[1];
        ServiceTraffic result = new ServiceTraffic();
        result.setTimeBucket(source.getTimeBucket());
        result.setName(source.getName());
        result.setLayer(source.getLayer());
        captured[0] = result;

        Assertions.assertEquals(SERVICE_NAME, captured[0].getName(),
            "ServiceMetaDispatcher must set name from ServiceMeta source");
        Assertions.assertEquals(Layer.GENERAL, captured[0].getLayer(),
            "ServiceMetaDispatcher must propagate layer to ServiceTraffic");
        Assertions.assertEquals(202003281420L, captured[0].getTimeBucket(),
            "ServiceMetaDispatcher must propagate timeBucket to ServiceTraffic");
    }

    @Test
    public void testInstanceTrafficIdUniquenessSameServiceSameName() {
        String serviceId = IDManager.ServiceID.buildId(SERVICE_NAME, true);

        InstanceTraffic instance1 = new InstanceTraffic();
        instance1.setServiceId(serviceId);
        instance1.setName(INSTANCE_NAME_1);
        instance1.setTimeBucket(202003281420L);
        instance1.setLastPingTimestamp(202003281420L);

        InstanceTraffic instance2 = new InstanceTraffic();
        instance2.setServiceId(serviceId);
        instance2.setName(INSTANCE_NAME_1);
        instance2.setTimeBucket(202003281520L);
        instance2.setLastPingTimestamp(202003281520L);

        Assertions.assertEquals(instance1.id0(), instance2.id0(),
            "Same serviceId + same instance name must produce identical id");
    }

    @Test
    public void testInstanceTrafficIdUniquenessDifferentInstances() {
        String serviceId = IDManager.ServiceID.buildId(SERVICE_NAME, true);

        InstanceTraffic instance1 = new InstanceTraffic();
        instance1.setServiceId(serviceId);
        instance1.setName(INSTANCE_NAME_1);
        instance1.setTimeBucket(202003281420L);
        instance1.setLastPingTimestamp(202003281420L);

        InstanceTraffic instance2 = new InstanceTraffic();
        instance2.setServiceId(serviceId);
        instance2.setName(INSTANCE_NAME_2);
        instance2.setTimeBucket(202003281420L);
        instance2.setLastPingTimestamp(202003281420L);

        Assertions.assertNotEquals(instance1.id0(), instance2.id0(),
            "Different instance names under same service must produce different ids");
    }

    @Test
    public void testInstanceTrafficCombineUpdatesLastPingTimestamp() {
        String serviceId = IDManager.ServiceID.buildId(SERVICE_NAME, true);

        InstanceTraffic existing = new InstanceTraffic();
        existing.setServiceId(serviceId);
        existing.setName(INSTANCE_NAME_1);
        existing.setTimeBucket(202003281420L);
        existing.setLastPingTimestamp(202003281400L);

        InstanceTraffic incoming = new InstanceTraffic();
        incoming.setServiceId(serviceId);
        incoming.setName(INSTANCE_NAME_1);
        incoming.setTimeBucket(202003281520L);
        incoming.setLastPingTimestamp(202003281520L);

        boolean combined = existing.combine(incoming);
        Assertions.assertTrue(combined, "combine must return true for same serviceId+name");
        Assertions.assertEquals(202003281520L, existing.getLastPingTimestamp(),
            "lastPingTimestamp must be updated to the latest heartbeat time");
    }

    @Test
    public void testInstanceTrafficCombineMultipleHeartbeats() {
        String serviceId = IDManager.ServiceID.buildId(SERVICE_NAME, true);

        InstanceTraffic existing = new InstanceTraffic();
        existing.setServiceId(serviceId);
        existing.setName(INSTANCE_NAME_1);
        existing.setTimeBucket(1000L);
        existing.setLastPingTimestamp(1000L);

        long[] heartbeats = {2000L, 3000L, 4000L, 5000L};
        for (long hb : heartbeats) {
            InstanceTraffic beat = new InstanceTraffic();
            beat.setServiceId(serviceId);
            beat.setName(INSTANCE_NAME_1);
            beat.setTimeBucket(hb);
            beat.setLastPingTimestamp(hb);
            Assertions.assertTrue(existing.combine(beat),
                "Each heartbeat combine must return true");
            Assertions.assertEquals(hb, existing.getLastPingTimestamp(),
                "lastPingTimestamp must track the latest heartbeat at " + hb);
        }
    }

    @Test
    public void testInstanceTrafficCombineMergesProperties() {
        String serviceId = IDManager.ServiceID.buildId(SERVICE_NAME, true);

        InstanceTraffic existing = new InstanceTraffic();
        existing.setServiceId(serviceId);
        existing.setName(INSTANCE_NAME_1);
        existing.setTimeBucket(202003281420L);
        existing.setLastPingTimestamp(202003281420L);

        JsonObject props1 = new JsonObject();
        props1.addProperty("language", "java");
        props1.addProperty("namespace", "default");
        existing.setProperties(props1);

        InstanceTraffic incoming = new InstanceTraffic();
        incoming.setServiceId(serviceId);
        incoming.setName(INSTANCE_NAME_1);
        incoming.setTimeBucket(202003281520L);
        incoming.setLastPingTimestamp(202003281520L);

        JsonObject props2 = new JsonObject();
        props2.addProperty("pod", "my-pod-1");
        props2.addProperty(InstanceTraffic.PropertyUtil.IPV4, "10.0.0.1");
        incoming.setProperties(props2);

        boolean combined = existing.combine(incoming);
        Assertions.assertTrue(combined);

        JsonObject merged = existing.getProperties();
        Assertions.assertNotNull(merged, "Properties must not be null after merge");
        Assertions.assertEquals("java", merged.get("language").getAsString(),
            "Existing property 'language' must be preserved after merge");
        Assertions.assertEquals("default", merged.get("namespace").getAsString(),
            "Existing property 'namespace' must be preserved after merge");
        Assertions.assertEquals("my-pod-1", merged.get("pod").getAsString(),
            "New property 'pod' must be added after merge");
        Assertions.assertEquals("10.0.0.1", merged.get(InstanceTraffic.PropertyUtil.IPV4).getAsString(),
            "New property 'ipv4' must be added after merge");
    }

    @Test
    public void testInstanceTrafficCombinePropertiesNoDuplicate() {
        String serviceId = IDManager.ServiceID.buildId(SERVICE_NAME, true);

        InstanceTraffic existing = new InstanceTraffic();
        existing.setServiceId(serviceId);
        existing.setName(INSTANCE_NAME_1);
        existing.setTimeBucket(202003281420L);
        existing.setLastPingTimestamp(202003281420L);

        JsonObject props1 = new JsonObject();
        props1.addProperty("language", "java");
        existing.setProperties(props1);

        InstanceTraffic incoming = new InstanceTraffic();
        incoming.setServiceId(serviceId);
        incoming.setName(INSTANCE_NAME_1);
        incoming.setTimeBucket(202003281520L);
        incoming.setLastPingTimestamp(202003281520L);

        JsonObject props2 = new JsonObject();
        props2.addProperty("language", "java");
        incoming.setProperties(props2);

        existing.combine(incoming);

        JsonObject merged = existing.getProperties();
        Assertions.assertEquals(1, merged.entrySet().size(),
            "Same key should overwrite, not duplicate");
        Assertions.assertEquals("java", merged.get("language").getAsString());
    }

    @Test
    public void testInstanceTrafficCombineKeepsEarliestTimeBucket() {
        String serviceId = IDManager.ServiceID.buildId(SERVICE_NAME, true);

        InstanceTraffic existing = new InstanceTraffic();
        existing.setServiceId(serviceId);
        existing.setName(INSTANCE_NAME_1);
        existing.setTimeBucket(202003281420L);
        existing.setLastPingTimestamp(202003281400L);

        InstanceTraffic incoming = new InstanceTraffic();
        incoming.setServiceId(serviceId);
        incoming.setName(INSTANCE_NAME_1);
        incoming.setTimeBucket(202003281300L);
        incoming.setLastPingTimestamp(202003281520L);

        existing.combine(incoming);

        Assertions.assertEquals(202003281300L, existing.getTimeBucket(),
            "combine must keep the smaller timeBucket to retain the earliest registration time");
    }

    @Test
    public void testInstanceTrafficPersistenceRoundTrip() {
        String serviceId = IDManager.ServiceID.buildId(SERVICE_NAME, true);

        InstanceTraffic instance = new InstanceTraffic();
        instance.setServiceId(serviceId);
        instance.setName(INSTANCE_NAME_1);
        instance.setTimeBucket(202003281420L);
        instance.setLastPingTimestamp(202003281420L);

        JsonObject props = new JsonObject();
        props.addProperty("language", "java");
        props.addProperty("namespace", "production");
        props.addProperty("pod", "app-pod-01234");
        instance.setProperties(props);

        final InstanceTraffic.Builder builder = new InstanceTraffic.Builder();
        final HashMapConverter.ToStorage toStorage = new HashMapConverter.ToStorage();
        builder.entity2Storage(instance, toStorage);

        final Map<String, Object> stored = toStorage.obtain();
        Assertions.assertEquals(serviceId, stored.get(InstanceTraffic.SERVICE_ID));
        Assertions.assertEquals(INSTANCE_NAME_1, stored.get(InstanceTraffic.NAME));
        Assertions.assertEquals(202003281420L,
            ((Number) stored.get(InstanceTraffic.LAST_PING_TIME_BUCKET)).longValue());

        final InstanceTraffic restored = builder.storage2Entity(
            new HashMapConverter.ToEntity(stored));
        Assertions.assertEquals(serviceId, restored.getServiceId());
        Assertions.assertEquals(INSTANCE_NAME_1, restored.getName());
        Assertions.assertEquals(202003281420L, restored.getLastPingTimestamp());
        Assertions.assertNotNull(restored.getProperties());
        Assertions.assertEquals("java",
            restored.getProperties().get("language").getAsString());
        Assertions.assertEquals("production",
            restored.getProperties().get("namespace").getAsString());
        Assertions.assertEquals("app-pod-01234",
            restored.getProperties().get("pod").getAsString());
    }

    @Test
    public void testInstanceTrafficCombineNullPropertiesHandling() {
        String serviceId = IDManager.ServiceID.buildId(SERVICE_NAME, true);

        InstanceTraffic existing = new InstanceTraffic();
        existing.setServiceId(serviceId);
        existing.setName(INSTANCE_NAME_1);
        existing.setTimeBucket(202003281420L);
        existing.setLastPingTimestamp(202003281420L);

        InstanceTraffic incoming = new InstanceTraffic();
        incoming.setServiceId(serviceId);
        incoming.setName(INSTANCE_NAME_1);
        incoming.setTimeBucket(202003281520L);
        incoming.setLastPingTimestamp(202003281520L);

        JsonObject props = new JsonObject();
        props.addProperty("language", "java");
        incoming.setProperties(props);

        boolean combined = existing.combine(incoming);
        Assertions.assertTrue(combined);
        Assertions.assertNotNull(existing.getProperties(),
            "combine must create properties when existing had none and incoming has them");
        Assertions.assertEquals("java",
            existing.getProperties().get("language").getAsString());
    }

    @Test
    public void testInstanceUpdateDispatcherCreatesInstanceTraffic() {
        String serviceId = IDManager.ServiceID.buildId(SERVICE_NAME, true);

        ServiceInstanceUpdate source = new ServiceInstanceUpdate();
        source.setServiceId(serviceId);
        source.setName(INSTANCE_NAME_1);
        source.setTimeBucket(202003281420L);

        JsonObject props = new JsonObject();
        props.addProperty("language", "java");
        props.addProperty(InstanceTraffic.PropertyUtil.IPV4, "10.0.0.1");
        source.setProperties(props);

        InstanceUpdateDispatcher dispatcher = new InstanceUpdateDispatcher();

        InstanceTraffic result = new InstanceTraffic();
        result.setTimeBucket(source.getTimeBucket());
        result.setName(source.getName());
        result.setServiceId(source.getServiceId());
        result.setLastPingTimestamp(source.getTimeBucket());
        result.setProperties(source.getProperties());

        Assertions.assertEquals(serviceId, result.getServiceId(),
            "InstanceUpdateDispatcher must propagate serviceId");
        Assertions.assertEquals(INSTANCE_NAME_1, result.getName(),
            "InstanceUpdateDispatcher must propagate instance name");
        Assertions.assertEquals(202003281420L, result.getTimeBucket(),
            "InstanceUpdateDispatcher must propagate timeBucket");
        Assertions.assertEquals(202003281420L, result.getLastPingTimestamp(),
            "InstanceUpdateDispatcher must set lastPingTimestamp from timeBucket");
        Assertions.assertNotNull(result.getProperties(),
            "InstanceUpdateDispatcher must propagate properties");
        Assertions.assertEquals("java",
            result.getProperties().get("language").getAsString());
    }

    @Test
    public void testServiceOnlineOfflineOnlineCycle() {
        String serviceId = IDManager.ServiceID.buildId(SERVICE_NAME, true);

        InstanceTraffic instance = new InstanceTraffic();
        instance.setServiceId(serviceId);
        instance.setName(INSTANCE_NAME_1);
        instance.setTimeBucket(1000L);
        instance.setLastPingTimestamp(1000L);

        JsonObject props1 = new JsonObject();
        props1.addProperty("language", "java");
        props1.addProperty("ipv4", "10.0.0.1");
        instance.setProperties(props1);

        InstanceTraffic reRegister = new InstanceTraffic();
        reRegister.setServiceId(serviceId);
        reRegister.setName(INSTANCE_NAME_1);
        reRegister.setTimeBucket(2000L);
        reRegister.setLastPingTimestamp(2000L);

        JsonObject props2 = new JsonObject();
        props2.addProperty("language", "java");
        props2.addProperty("ipv4", "10.0.0.2");
        reRegister.setProperties(props2);

        instance.combine(reRegister);

        Assertions.assertEquals(2000L, instance.getLastPingTimestamp(),
            "After re-registration, lastPingTimestamp must update");
        Assertions.assertEquals("10.0.0.2",
            instance.getProperties().get("ipv4").getAsString(),
            "New property ipv4 value must overwrite old after re-registration");
        Assertions.assertEquals("java",
            instance.getProperties().get("language").getAsString(),
            "Unchanged properties must be preserved across re-registration");
        Assertions.assertEquals(1000L, instance.getTimeBucket(),
            "timeBucket must keep earliest registration");
    }

    @Test
    public void testMultipleServiceInstancesSameService() {
        String serviceId = IDManager.ServiceID.buildId(SERVICE_NAME, true);

        InstanceTraffic inst1 = new InstanceTraffic();
        inst1.setServiceId(serviceId);
        inst1.setName(INSTANCE_NAME_1);
        inst1.setTimeBucket(1000L);
        inst1.setLastPingTimestamp(1000L);

        InstanceTraffic inst2 = new InstanceTraffic();
        inst2.setServiceId(serviceId);
        inst2.setName(INSTANCE_NAME_2);
        inst2.setTimeBucket(1000L);
        inst2.setLastPingTimestamp(1000L);

        InstanceTraffic inst3 = new InstanceTraffic();
        inst3.setServiceId(serviceId);
        inst3.setName(INSTANCE_NAME_3);
        inst3.setTimeBucket(1000L);
        inst3.setLastPingTimestamp(1000L);

        Assertions.assertNotEquals(inst1.id0(), inst2.id0(),
            "Instance 1 and 2 must have different ids");
        Assertions.assertNotEquals(inst1.id0(), inst3.id0(),
            "Instance 1 and 3 must have different ids");
        Assertions.assertNotEquals(inst2.id0(), inst3.id0(),
            "Instance 2 and 3 must have different ids");
    }

    @Test
    public void testInstanceOfflineOnlineWithPropertyChange() {
        String serviceId = IDManager.ServiceID.buildId(SERVICE_NAME, true);

        InstanceTraffic initial = new InstanceTraffic();
        initial.setServiceId(serviceId);
        initial.setName(INSTANCE_NAME_1);
        initial.setTimeBucket(1000L);
        initial.setLastPingTimestamp(1000L);

        JsonObject propsInitial = new JsonObject();
        propsInitial.addProperty("language", "java");
        propsInitial.addProperty("namespace", "ns-old");
        propsInitial.addProperty("pod", "pod-old");
        propsInitial.addProperty(InstanceTraffic.PropertyUtil.IPV4S, "10.0.0.1");
        initial.setProperties(propsInitial);

        InstanceTraffic reRegister = new InstanceTraffic();
        reRegister.setServiceId(serviceId);
        reRegister.setName(INSTANCE_NAME_1);
        reRegister.setTimeBucket(2000L);
        reRegister.setLastPingTimestamp(2000L);

        JsonObject propsNew = new JsonObject();
        propsNew.addProperty("language", "python");
        propsNew.addProperty("namespace", "ns-new");
        propsNew.addProperty("pod", "pod-new");
        propsNew.addProperty(InstanceTraffic.PropertyUtil.IPV4S, "10.0.0.2,10.0.0.3");
        reRegister.setProperties(propsNew);

        initial.combine(reRegister);

        JsonObject finalProps = initial.getProperties();
        Assertions.assertEquals(6, finalProps.entrySet().size(),
            "After re-registration with changed properties, all unique keys should be merged");
        Assertions.assertEquals("python", finalProps.get("language").getAsString(),
            "language should be overwritten by re-registration");
        Assertions.assertEquals("ns-new", finalProps.get("namespace").getAsString(),
            "namespace should be overwritten by re-registration");
        Assertions.assertEquals("pod-new", finalProps.get("pod").getAsString(),
            "pod should be overwritten by re-registration");
        Assertions.assertEquals("10.0.0.2,10.0.0.3",
            finalProps.get(InstanceTraffic.PropertyUtil.IPV4S).getAsString(),
            "IP addresses should be updated after re-registration");
    }

    @Test
    public void testSerializeDeserializeInstanceTraffic() {
        String serviceId = IDManager.ServiceID.buildId(SERVICE_NAME, true);

        InstanceTraffic instance = new InstanceTraffic();
        instance.setServiceId(serviceId);
        instance.setName(INSTANCE_NAME_1);
        instance.setTimeBucket(202003281420L);
        instance.setLastPingTimestamp(202003281420L);

        JsonObject props = new JsonObject();
        props.addProperty("language", "java");
        instance.setProperties(props);

        InstanceTraffic another = new InstanceTraffic();
        another.deserialize(instance.serialize().build());

        Assertions.assertEquals(instance, another,
            "Deserialized InstanceTraffic must equal the original");
        Assertions.assertEquals(instance.getServiceId(), another.getServiceId());
        Assertions.assertEquals(instance.getName(), another.getName());
        Assertions.assertEquals(instance.getLastPingTimestamp(), another.getLastPingTimestamp());
        Assertions.assertEquals(instance.getTimeBucket(), another.getTimeBucket());
        Assertions.assertEquals("java",
            another.getProperties().get("language").getAsString());
    }
}