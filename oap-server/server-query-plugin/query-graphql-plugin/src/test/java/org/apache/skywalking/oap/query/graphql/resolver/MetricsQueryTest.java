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

import org.apache.skywalking.oap.server.core.analysis.metrics.DataLabel;
import org.apache.skywalking.oap.server.core.analysis.metrics.DataTable;
import org.apache.skywalking.oap.server.core.query.MetricsQueryService;
import org.apache.skywalking.oap.server.core.query.PointOfTime;
import org.apache.skywalking.oap.server.core.query.enumeration.Step;
import org.apache.skywalking.oap.server.core.query.input.Duration;
import org.apache.skywalking.oap.server.core.query.input.MetricsCondition;
import org.apache.skywalking.oap.server.core.query.input.TopNCondition;
import org.apache.skywalking.oap.server.core.query.type.Entity;
import org.apache.skywalking.oap.server.core.query.type.HeatMap;
import org.apache.skywalking.oap.server.core.query.type.IntValues;
import org.apache.skywalking.oap.server.core.query.type.KVInt;
import org.apache.skywalking.oap.server.core.query.type.KeyValue;
import org.apache.skywalking.oap.server.core.query.type.MetricsValues;
import org.apache.skywalking.oap.server.core.query.type.NullableValue;
import org.apache.skywalking.oap.server.core.query.type.SelectedRecord;
import org.apache.skywalking.oap.server.core.storage.annotation.ValueColumnMetadata;
import org.apache.skywalking.oap.server.core.storage.query.IMetricsQueryDAO;
import org.apache.skywalking.oap.server.library.module.ModuleManager;
import org.apache.skywalking.oap.server.library.module.ModuleProvider;
import org.apache.skywalking.oap.server.library.module.ModuleProviderHolder;
import org.apache.skywalking.oap.server.library.module.ModuleServiceHolder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MetricsQueryTest {

    @Mock
    private ModuleManager moduleManager;

    @Mock
    private ModuleProviderHolder providerHolder;

    @Mock
    private ModuleServiceHolder serviceHolder;

    @Mock
    private IMetricsQueryDAO metricsQueryDAO;

    private MetricsQueryService metricsQueryService;

    @BeforeEach
    void setUp() {
        when(moduleManager.find(org.apache.skywalking.oap.server.core.CoreModule.NAME))
            .thenReturn(providerHolder);
        when(providerHolder.provider()).thenReturn(serviceHolder);

        metricsQueryService = new MetricsQueryService(moduleManager);
        when(serviceHolder.getService(IMetricsQueryDAO.class)).thenReturn(metricsQueryDAO);
    }

    @Test
    void readMetricsValue_shouldReturnDefaultValue_whenStorageReturnsEmpty() throws Exception {
        MetricsValues emptyValues = new MetricsValues();
        emptyValues.setValues(new IntValues());

        when(metricsQueryDAO.readMetricsValuesDebuggable(
            any(MetricsCondition.class), anyString(), any(Duration.class)
        )).thenReturn(emptyValues);

        MetricsCondition condition = buildMetricsCondition("service_instance_jvm_cpu", "service-1");
        Duration duration = buildDuration("2026-05-20 0000", "2026-05-20 2359");

        NullableValue result = metricsQueryService.readMetricsValue(condition, duration);

        assertThat(result.getValue()).isNotNull();
        assertThat(result.isNullValue()).isTrue();
    }

    @Test
    void readMetricsValue_shouldReturnAverage_whenStorageHasData() throws Exception {
        MetricsValues values = new MetricsValues();
        IntValues intValues = new IntValues();
        intValues.addKVInt(new KVInt("point-1", 100, false));
        intValues.addKVInt(new KVInt("point-2", 200, false));
        intValues.addKVInt(new KVInt("point-3", 300, false));
        values.setValues(intValues);

        when(metricsQueryDAO.readMetricsValuesDebuggable(
            any(MetricsCondition.class), anyString(), any(Duration.class)
        )).thenReturn(values);

        MetricsCondition condition = buildMetricsCondition("service_instance_jvm_cpu", "service-1");
        Duration duration = buildDuration("2026-05-20 0000", "2026-05-20 2359");

        NullableValue result = metricsQueryService.readMetricsValue(condition, duration);

        assertThat(result.getValue()).isEqualTo(200L);
        assertThat(result.isNullValue()).isFalse();
    }

    @Test
    void readMetricsValues_shouldReturnEmptyValues_whenEntityInvalid() throws Exception {
        MetricsCondition condition = new MetricsCondition();
        condition.setName("service_instance_jvm_cpu");
        Entity invalidEntity = new Entity();
        invalidEntity.setNormalServiceName("");
        condition.setEntity(invalidEntity);

        Duration duration = buildDuration("2026-05-20 0000", "2026-05-20 2359");

        MetricsValues result = metricsQueryService.readMetricsValues(condition, duration);

        assertThat(result).isNotNull();
        assertThat(result.getValues().getValues()).isEmpty();
    }

    @Test
    void readMetricsValues_shouldHandleTimeBucketBoundary_atStartBoundary() throws Exception {
        MetricsValues values = new MetricsValues();
        IntValues intValues = new IntValues();
        intValues.addKVInt(new KVInt("202605200000_service-1", 50, false));
        values.setValues(intValues);

        when(metricsQueryDAO.readMetricsValuesDebuggable(
            any(MetricsCondition.class), anyString(), any(Duration.class)
        )).thenReturn(values);

        Duration duration = buildDuration("2026-05-20 0000", "2026-05-20 0001");

        MetricsCondition condition = buildMetricsCondition("service_instance_jvm_cpu", "service-1");
        MetricsValues result = metricsQueryService.readMetricsValues(condition, duration);

        assertThat(result.getValues().getValues()).hasSize(1);
        assertThat(result.getValues().getValues().get(0).getValue()).isEqualTo(50);
    }

    @Test
    void readMetricsValues_shouldHandleTimeBucketBoundary_atEndBoundary() throws Exception {
        MetricsValues values = new MetricsValues();
        IntValues intValues = new IntValues();
        intValues.addKVInt(new KVInt("202605202359_service-1", 75, false));
        values.setValues(intValues);

        when(metricsQueryDAO.readMetricsValuesDebuggable(
            any(MetricsCondition.class), anyString(), any(Duration.class)
        )).thenReturn(values);

        Duration duration = buildDuration("2026-05-20 2358", "2026-05-20 2359");

        MetricsCondition condition = buildMetricsCondition("service_instance_jvm_cpu", "service-1");
        MetricsValues result = metricsQueryService.readMetricsValues(condition, duration);

        assertThat(result.getValues().getValues()).hasSize(1);
        assertThat(result.getValues().getValues().get(0).getValue()).isEqualTo(75);
    }

    @Test
    void readMetricsValues_shouldHandleTimeBucketBoundary_crossMultipleBuckets() throws Exception {
        MetricsValues values = new MetricsValues();
        IntValues intValues = new IntValues();
        intValues.addKVInt(new KVInt("202605200000_service-1", 10, false));
        intValues.addKVInt(new KVInt("202605200001_service-1", 20, false));
        intValues.addKVInt(new KVInt("202605200002_service-1", 30, false));
        intValues.addKVInt(new KVInt("202605200003_service-1", 40, false));
        intValues.addKVInt(new KVInt("202605200004_service-1", 50, false));
        values.setValues(intValues);

        when(metricsQueryDAO.readMetricsValuesDebuggable(
            any(MetricsCondition.class), anyString(), any(Duration.class)
        )).thenReturn(values);

        Duration duration = buildDuration("2026-05-20 0000", "2026-05-20 0004");

        MetricsCondition condition = buildMetricsCondition("service_instance_jvm_cpu", "service-1");
        MetricsValues result = metricsQueryService.readMetricsValues(condition, duration);

        assertThat(result.getValues().getValues()).hasSize(5);
    }

    @Test
    void readMetricsValues_shouldHandleServiceInstanceDimension() throws Exception {
        MetricsValues values = new MetricsValues();
        IntValues intValues = new IntValues();
        intValues.addKVInt(new KVInt("202605200000_service-1_instance-1", 80, false));
        intValues.addKVInt(new KVInt("202605200001_service-1_instance-1", 85, false));
        values.setValues(intValues);

        when(metricsQueryDAO.readMetricsValuesDebuggable(
            any(MetricsCondition.class), anyString(), any(Duration.class)
        )).thenReturn(values);

        MetricsCondition condition = buildMetricsConditionForInstance("service_instance_jvm_cpu", "service-1", "instance-1");
        Duration duration = buildDuration("2026-05-20 0000", "2026-05-20 0001");

        MetricsValues result = metricsQueryService.readMetricsValues(condition, duration);

        assertThat(result.getValues().getValues()).hasSize(2);
    }

    @Test
    void readLabeledMetricsValues_shouldHandleMultipleLabels() throws Exception {
        List<MetricsValues> labeledValues = new ArrayList<>();

        MetricsValues cpuValues = new MetricsValues();
        cpuValues.setLabel("cpu");
        IntValues cpuIntValues = new IntValues();
        cpuIntValues.addKVInt(new KVInt("202605200000_service-1", 60, false));
        cpuValues.setValues(cpuIntValues);
        labeledValues.add(cpuValues);

        MetricsValues memoryValues = new MetricsValues();
        memoryValues.setLabel("memory");
        IntValues memoryIntValues = new IntValues();
        memoryIntValues.addKVInt(new KVInt("202605200000_service-1", 70, false));
        memoryValues.setValues(memoryIntValues);
        labeledValues.add(memoryValues);

        when(metricsQueryDAO.readLabeledMetricsValuesDebuggable(
            any(MetricsCondition.class), anyString(), anyList(), any(Duration.class)
        )).thenReturn(labeledValues);

        MetricsCondition condition = buildMetricsCondition("service_instance_jvm_cpu", "service-1");
        Duration duration = buildDuration("2026-05-20 0000", "2026-05-20 0000");

        List<KeyValue> labels = Arrays.asList(
            new KeyValue("cpu", "cpu"),
            new KeyValue("memory", "memory")
        );

        List<MetricsValues> result = metricsQueryService.readLabeledMetricsValues(condition, labels, duration);

        assertThat(result).hasSize(2);
        assertThat(result.get(0).getLabel()).isEqualTo("cpu");
        assertThat(result.get(1).getLabel()).isEqualTo("memory");
    }

    @Test
    void readHeatMap_shouldReturnEmptyHeatMap_whenEntityInvalid() throws Exception {
        MetricsCondition condition = new MetricsCondition();
        condition.setName("service_instance_jvm_cpu");
        Entity invalidEntity = new Entity();
        invalidEntity.setNormalServiceName("");
        condition.setEntity(invalidEntity);

        Duration duration = buildDuration("2026-05-20 0000", "2026-05-20 2359");

        HeatMap result = metricsQueryService.readHeatMap(condition, duration);

        assertThat(result).isNotNull();
    }

    @Test
    void readMetricsValues_shouldHandleEmptyValueFlags() throws Exception {
        MetricsValues values = new MetricsValues();
        IntValues intValues = new IntValues();
        intValues.addKVInt(new KVInt("202605200000_service-1", 0, true));
        intValues.addKVInt(new KVInt("202605200001_service-1", 100, false));
        intValues.addKVInt(new KVInt("202605200002_service-1", 0, true));
        values.setValues(intValues);

        when(metricsQueryDAO.readMetricsValuesDebuggable(
            any(MetricsCondition.class), anyString(), any(Duration.class)
        )).thenReturn(values);

        MetricsCondition condition = buildMetricsCondition("service_instance_jvm_cpu", "service-1");
        Duration duration = buildDuration("2026-05-20 0000", "2026-05-20 0002");

        MetricsValues result = metricsQueryService.readMetricsValues(condition, duration);

        assertThat(result.getValues().getValues()).hasSize(3);
        assertThat(result.getValues().getValues().get(0).isEmptyValue()).isTrue();
        assertThat(result.getValues().getValues().get(1).isEmptyValue()).isFalse();
        assertThat(result.getValues().getValues().get(2).isEmptyValue()).isTrue();
    }

    @Test
    void readMetricsValues_shouldConsistentAcrossMultipleMetrics() throws Exception {
        MetricsValues cpuValues = new MetricsValues();
        IntValues cpuIntValues = new IntValues();
        cpuIntValues.addKVInt(new KVInt("202605200000_service-1", 50, false));
        cpuValues.setValues(cpuIntValues);

        MetricsValues memoryValues = new MetricsValues();
        IntValues memoryIntValues = new IntValues();
        memoryIntValues.addKVInt(new KVInt("202605200000_service-1", 70, false));
        memoryValues.setValues(memoryIntValues);

        when(metricsQueryDAO.readMetricsValuesDebuggable(
            any(MetricsCondition.class), eq("value"), any(Duration.class)
        )).thenReturn(cpuValues).thenReturn(memoryValues);

        MetricsCondition cpuCondition = buildMetricsCondition("service_instance_jvm_cpu", "service-1");
        MetricsCondition memoryCondition = buildMetricsCondition("service_instance_jvm_memory", "service-1");
        Duration duration = buildDuration("2026-05-20 0000", "2026-05-20 0000");

        MetricsValues cpuResult = metricsQueryService.readMetricsValues(cpuCondition, duration);
        MetricsValues memoryResult = metricsQueryService.readMetricsValues(memoryCondition, duration);

        assertThat(cpuResult.getValues().getValues()).hasSize(1);
        assertThat(memoryResult.getValues().getValues()).hasSize(1);
    }

    @Test
    void readMetricsValue_shouldFilterEmptyValuesWhenCalculatingAverage() throws Exception {
        MetricsValues values = new MetricsValues();
        IntValues intValues = new IntValues();
        intValues.addKVInt(new KVInt("point-1", 0, true));
        intValues.addKVInt(new KVInt("point-2", 100, false));
        intValues.addKVInt(new KVInt("point-3", 0, true));
        intValues.addKVInt(new KVInt("point-4", 200, false));
        values.setValues(intValues);

        when(metricsQueryDAO.readMetricsValuesDebuggable(
            any(MetricsCondition.class), anyString(), any(Duration.class)
        )).thenReturn(values);

        MetricsCondition condition = buildMetricsCondition("service_instance_jvm_cpu", "service-1");
        Duration duration = buildDuration("2026-05-20 0000", "2026-05-20 2359");

        NullableValue result = metricsQueryService.readMetricsValue(condition, duration);

        assertThat(result.getValue()).isEqualTo(150L);
        assertThat(result.isNullValue()).isFalse();
    }

    private MetricsCondition buildMetricsCondition(String metricName, String serviceName) {
        MetricsCondition condition = new MetricsCondition();
        condition.setName(metricName);
        Entity entity = new Entity();
        entity.setNormalServiceName(serviceName);
        condition.setEntity(entity);
        return condition;
    }

    private MetricsCondition buildMetricsConditionForInstance(String metricName, String serviceName, String instanceName) {
        MetricsCondition condition = new MetricsCondition();
        condition.setName(metricName);
        Entity entity = new Entity();
        entity.setNormalServiceName(serviceName);
        entity.setNormalInstanceName(instanceName);
        condition.setEntity(entity);
        return condition;
    }

    private Duration buildDuration(String start, String end) {
        Duration duration = new Duration();
        duration.setStart(start);
        duration.setEnd(end);
        duration.setStep(Step.MINUTE);
        return duration;
    }
}
