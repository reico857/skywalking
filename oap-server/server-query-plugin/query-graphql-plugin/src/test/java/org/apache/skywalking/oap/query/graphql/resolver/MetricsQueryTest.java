/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */

package org.apache.skywalking.oap.query.graphql.resolver;

import java.util.List;
import org.apache.skywalking.oap.server.core.CoreModule;
import org.apache.skywalking.oap.server.core.query.MetricsQueryService;
import org.apache.skywalking.oap.server.core.query.PointOfTime;
import org.apache.skywalking.oap.server.core.query.enumeration.Step;
import org.apache.skywalking.oap.server.core.query.input.Duration;
import org.apache.skywalking.oap.server.core.query.input.Entity;
import org.apache.skywalking.oap.server.core.query.input.MetricsCondition;
import org.apache.skywalking.oap.server.core.query.type.KVInt;
import org.apache.skywalking.oap.server.core.query.type.KeyValue;
import org.apache.skywalking.oap.server.core.query.type.MetricsValues;
import org.apache.skywalking.oap.server.core.source.DefaultScopeDefine;
import org.apache.skywalking.oap.server.core.storage.annotation.Column;
import org.apache.skywalking.oap.server.core.storage.annotation.ValueColumnMetadata;
import org.apache.skywalking.oap.server.library.module.ModuleManager;
import org.apache.skywalking.oap.server.library.module.ModuleProviderHolder;
import org.apache.skywalking.oap.server.library.module.ModuleServiceHolder;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MetricsQueryTest {
    private static final String METRIC_NAME = "graphql_test_service_instance_metric";

    @Mock
    private ModuleManager moduleManager;

    @Mock
    private ModuleProviderHolder providerHolder;

    @Mock
    private ModuleServiceHolder serviceHolder;

    @Mock
    private MetricsQueryService metricsQueryService;

    private MetricsQuery query;

    @BeforeAll
    static void registerMetricMetadata() {
        ValueColumnMetadata.INSTANCE.putIfAbsent(
            METRIC_NAME,
            "value",
            Column.ValueDataType.COMMON_VALUE,
            0,
            DefaultScopeDefine.SERVICE_INSTANCE
        );
    }

    @BeforeEach
    void setUp() {
        when(moduleManager.find(CoreModule.NAME)).thenReturn(providerHolder);
        when(providerHolder.provider()).thenReturn(serviceHolder);
        when(serviceHolder.getService(MetricsQueryService.class)).thenReturn(metricsQueryService);
        query = new MetricsQuery(moduleManager);
    }

    @Test
    void readMetricsValues_backfillsBoundaryBucketsAndPreservesChronologicalOrder() throws Exception {
        MetricsCondition condition = condition();
        Duration duration = duration();
        List<String> ids = pointIds(condition, duration);

        MetricsValues storageValues = new MetricsValues();
        storageValues.getValues().addKVInt(new KVInt(ids.get(2), 19, false));
        storageValues.getValues().addKVInt(new KVInt(ids.get(1), 7, false));
        when(metricsQueryService.readMetricsValues(condition, duration)).thenReturn(storageValues);

        MetricsValues result = query.readMetricsValues(condition, duration).join();

        assertEquals(3, result.getValues().getValues().size());
        assertEquals(ids.get(0), result.getValues().getValues().get(0).getId());
        assertTrue(result.getValues().getValues().get(0).isEmptyValue());
        assertEquals(0, result.getValues().getValues().get(0).getValue());
        assertEquals(ids.get(1), result.getValues().getValues().get(1).getId());
        assertEquals(7, result.getValues().getValues().get(1).getValue());
        assertEquals(ids.get(2), result.getValues().getValues().get(2).getId());
        assertEquals(19, result.getValues().getValues().get(2).getValue());
    }

    @Test
    void readMetricsValues_returnsStableEmptySeriesWhenStorageResultIsNull() throws Exception {
        MetricsCondition condition = condition();
        Duration duration = duration();
        List<String> ids = pointIds(condition, duration);
        when(metricsQueryService.readMetricsValues(condition, duration)).thenReturn(null);

        MetricsValues result = query.readMetricsValues(condition, duration).join();

        assertEquals(ids, result.getValues().getValues().stream().map(KVInt::getId).toList());
        assertTrue(result.getValues().getValues().stream().allMatch(KVInt::isEmptyValue));
    }

    @Test
    void readLabeledMetricsValues_keepsRequestedLabelsAndPadsMissingSeries() throws Exception {
        MetricsCondition condition = condition();
        Duration duration = duration();
        List<String> ids = pointIds(condition, duration);
        List<String> labels = List.of("cpu", "memory", "jvm");

        MetricsValues cpu = new MetricsValues();
        cpu.setLabel("cpu");
        cpu.getValues().addKVInt(new KVInt(ids.get(1), 3, false));
        cpu.getValues().addKVInt(new KVInt(ids.get(2), 5, false));

        MetricsValues jvm = new MetricsValues();
        jvm.setLabel("jvm");
        jvm.getValues().addKVInt(new KVInt(ids.get(2), 11, false));

        when(metricsQueryService.readLabeledMetricsValues(eq(condition), anyList(), eq(duration)))
            .thenReturn(List.of(cpu, jvm));

        List<MetricsValues> result = query.readLabeledMetricsValues(condition, labels, duration).join();

        assertEquals(labels, result.stream().map(MetricsValues::getLabel).toList());
        assertTrue(result.get(0).getValues().getValues().get(0).isEmptyValue());
        assertEquals(3, result.get(0).getValues().getValues().get(1).getValue());
        assertEquals(5, result.get(0).getValues().getValues().get(2).getValue());
        assertTrue(result.get(1).getValues().getValues().stream().allMatch(KVInt::isEmptyValue));
        assertEquals(11, result.get(2).getValues().getValues().get(2).getValue());
    }

    private MetricsCondition condition() {
        Entity entity = new Entity();
        entity.setServiceName("catalog-service");
        entity.setServiceInstanceName("instance-a");
        entity.setNormal(true);

        MetricsCondition condition = new MetricsCondition();
        condition.setName(METRIC_NAME);
        condition.setEntity(entity);
        return condition;
    }

    private Duration duration() {
        Duration duration = new Duration();
        duration.setStart("2025-01-01 00:00");
        duration.setEnd("2025-01-01 00:02");
        duration.setStep(Step.MINUTE);
        return duration;
    }

    private List<String> pointIds(MetricsCondition condition, Duration duration) {
        final String entityId = condition.getEntity().buildId();
        return duration.assembleDurationPoints().stream().map(point -> point.id(entityId)).toList();
    }
}
