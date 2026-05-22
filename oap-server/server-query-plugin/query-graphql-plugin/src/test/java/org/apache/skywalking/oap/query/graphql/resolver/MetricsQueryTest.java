package org.apache.skywalking.oap.query.graphql.resolver;

import org.apache.skywalking.oap.server.core.CoreModule;
import org.apache.skywalking.oap.server.core.query.AggregationQueryService;
import org.apache.skywalking.oap.server.core.query.MetricsMetadataQueryService;
import org.apache.skywalking.oap.server.core.query.MetricsQueryService;
import org.apache.skywalking.oap.server.core.query.RecordQueryService;
import org.apache.skywalking.oap.server.core.query.input.Duration;
import org.apache.skywalking.oap.server.core.query.input.Entity;
import org.apache.skywalking.oap.server.core.query.input.MetricsCondition;
import org.apache.skywalking.oap.server.core.query.type.MetricsValues;
import org.apache.skywalking.oap.server.core.query.type.NullableValue;
import org.apache.skywalking.oap.server.library.module.ModuleManager;
import org.apache.skywalking.oap.server.library.module.ModuleProviderHolder;
import org.apache.skywalking.oap.server.library.module.ModuleServiceHolder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class MetricsQueryTest {
    @Mock
    private ModuleManager moduleManager;

    @Mock
    private MetricsQueryService metricsQueryService;

    @Mock
    private AggregationQueryService aggregationQueryService;

    @Mock
    private RecordQueryService recordQueryService;

    @Mock
    private MetricsMetadataQueryService metricsMetadataQueryService;

    private MetricsQuery metricsQuery;

    @BeforeEach
    public void setup() {
        final ModuleProviderHolder m = mock(ModuleProviderHolder.class);
        when(moduleManager.find(CoreModule.NAME)).thenReturn(m);
        final ModuleServiceHolder s = mock(ModuleServiceHolder.class);
        when(m.provider()).thenReturn(s);
        
        when(s.getService(MetricsQueryService.class)).thenReturn(metricsQueryService);
        when(s.getService(AggregationQueryService.class)).thenReturn(aggregationQueryService);
        when(s.getService(RecordQueryService.class)).thenReturn(recordQueryService);
        when(s.getService(MetricsMetadataQueryService.class)).thenReturn(metricsMetadataQueryService);

        metricsQuery = new MetricsQuery(moduleManager);
    }

    @Test
    public void testReadMetricsValueNormal() throws Exception {
        MetricsCondition condition = new MetricsCondition();
        condition.setName("service_cpm");
        Entity entity = new Entity();
        entity.setServiceName("service1");
        entity.setNormal(true);
        condition.setEntity(entity);

        Duration duration = new Duration();
        // Assume start == end
        duration.setStart("2023-01-01 12:00");
        duration.setEnd("2023-01-01 12:00");
        duration.setStep(org.apache.skywalking.oap.server.core.query.enumeration.Step.MINUTE);

        when(metricsQueryService.readMetricsValue(any(MetricsCondition.class), any(Duration.class)))
            .thenReturn(new NullableValue(100L, false));

        CompletableFuture<Long> future = metricsQuery.readMetricsValue(condition, duration);
        Long result = future.get();
        assertEquals(100L, result);
    }

    @Test
    public void testReadMetricsValueDeletedInstance() throws Exception {
        MetricsCondition condition = new MetricsCondition();
        condition.setName("instance_cpm");
        Entity entity = new Entity();
        entity.setServiceName("service1");
        entity.setServiceInstanceName("deleted_instance");
        entity.setNormal(true);
        condition.setEntity(entity);

        Duration duration = new Duration();
        duration.setStart("2023-01-01 12:00");
        duration.setEnd("2023-01-01 12:05");
        duration.setStep(org.apache.skywalking.oap.server.core.query.enumeration.Step.MINUTE);

        // Instance deleted but metrics still exist
        when(metricsQueryService.readMetricsValue(any(MetricsCondition.class), any(Duration.class)))
            .thenReturn(new NullableValue(50L, false));

        CompletableFuture<Long> future = metricsQuery.readMetricsValue(condition, duration);
        Long result = future.get();
        assertEquals(50L, result);
    }

    @Test
    public void testReadNullableMetricsValueCrossBucket() throws Exception {
        MetricsCondition condition = new MetricsCondition();
        condition.setName("service_cpm");
        Entity entity = new Entity();
        entity.setServiceName("service1");
        entity.setNormal(true);
        condition.setEntity(entity);

        Duration duration = new Duration();
        duration.setStart("2023-01-01 11:59");
        duration.setEnd("2023-01-01 12:01");
        duration.setStep(org.apache.skywalking.oap.server.core.query.enumeration.Step.MINUTE);

        when(metricsQueryService.readMetricsValue(any(MetricsCondition.class), any(Duration.class)))
            .thenReturn(new NullableValue(0L, true)); // empty bucket

        CompletableFuture<NullableValue> future = metricsQuery.readNullableMetricsValue(condition, duration);
        NullableValue result = future.get();
        assertTrue(result.isEmptyValue());
    }

    @Test
    public void testReadLabeledMetricsValuesEmpty() throws Exception {
        MetricsCondition condition = new MetricsCondition();
        condition.setName("service_cpm");
        Entity entity = new Entity();
        entity.setServiceName("service1");
        entity.setNormal(true);
        condition.setEntity(entity);

        Duration duration = new Duration();
        duration.setStart("2023-01-01 12:00");
        duration.setEnd("2023-01-01 12:05");
        duration.setStep(org.apache.skywalking.oap.server.core.query.enumeration.Step.MINUTE);

        List<String> labels = Arrays.asList("0", "1");
        
        CompletableFuture<List<MetricsValues>> future = metricsQuery.readLabeledMetricsValues(condition, labels, duration);
        List<MetricsValues> result = future.get();
        // Verify default empty value logic in MetricsQuery
        assertNotNull(result);
        assertEquals(2, result.size());
        assertTrue(result.get(0).getValues().getValues().get(0).isEmptyValue());
    }
}
