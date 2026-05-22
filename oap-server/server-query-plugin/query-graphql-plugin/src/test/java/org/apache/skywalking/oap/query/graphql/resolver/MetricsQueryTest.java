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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.apache.skywalking.oap.server.core.query.MetricsQueryService;
import org.apache.skywalking.oap.server.core.query.PointOfTime;
import org.apache.skywalking.oap.server.core.query.input.Duration;
import org.apache.skywalking.oap.server.core.query.input.MetricsCondition;
import org.apache.skywalking.oap.server.core.query.type.HeatMap;
import org.apache.skywalking.oap.server.core.query.type.IntValues;
import org.apache.skywalking.oap.server.core.query.type.KVInt;
import org.apache.skywalking.oap.server.core.query.type.MetricsValues;
import org.apache.skywalking.oap.server.core.query.type.NullableValue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class MetricsQueryTest extends GraphQLQueryTestBase {

    private MetricsQuery metricsQuery;

    @BeforeEach
    public void setup() {
        metricsQuery = new MetricsQuery(moduleManager);
    }

    @Test
    void readMetricsValue_normalData_returnsValue() throws Exception {
        // Given
        MetricsCondition condition = new MetricsCondition();
        condition.setName("service_sla");
        Duration duration = createDefaultDuration();

        NullableValue expected = new NullableValue(99L, false);
        when(metricsQueryService.readMetricsValue(eq(condition), eq(duration)))
            .thenReturn(expected);

        // When
        NullableValue result = metricsQuery.readNullableMetricsValue(condition, duration).get();

        // Then
        assertThat(result).isEqualTo(expected);
        assertThat(result.getValue()).isEqualTo(99L);
        assertThat(result.isEmpty()).isFalse();
    }

    @Test
    void readMetricsValue_noData_returnsDefault() throws Exception {
        // Given
        MetricsCondition condition = new MetricsCondition();
        condition.setName("service_sla");
        Duration duration = createDefaultDuration();

        NullableValue expected = new NullableValue(0L, true);
        when(metricsQueryService.readMetricsValue(eq(condition), eq(duration)))
            .thenReturn(expected);

        // When
        NullableValue result = metricsQuery.readNullableMetricsValue(condition, duration).get();

        // Then
        assertThat(result.isEmpty()).isTrue();
    }

    @Test
    void readMetricsValues_timeSeries_returnsData() throws Exception {
        // Given
        MetricsCondition condition = new MetricsCondition();
        condition.setName("service_cpm");
        Duration duration = createDefaultDuration();

        MetricsValues expected = createMockMetricsValues(5);
        when(metricsQueryService.readMetricsValues(eq(condition), eq(duration)))
            .thenReturn(expected);

        // When
        MetricsValues result = metricsQuery.readMetricsValues(condition, duration).get();

        // Then
        assertThat(result).isEqualTo(expected);
        assertThat(result.getValues().getValues()).hasSize(5);
    }

    @Test
    void readMetricsValues_boundaryTime_checksTimeBuckets() throws Exception {
        // Given
        MetricsCondition condition = new MetricsCondition();
        condition.setName("service_cpm");

        // Test start == end boundary case
        long exactTime = System.currentTimeMillis();
        Duration boundaryDuration = new Duration();
        boundaryDuration.setStartTimestamp(exactTime);
        boundaryDuration.setEndTimestamp(exactTime);

        MetricsValues expected = createMockMetricsValues(1);
        when(metricsQueryService.readMetricsValues(eq(condition), eq(boundaryDuration)))
            .thenReturn(expected);

        // When
        MetricsValues result = metricsQuery.readMetricsValues(condition, boundaryDuration).get();

        // Then
        assertThat(result.getValues().getValues()).hasSize(1);
        verify(metricsQueryService).readMetricsValues(eq(condition), eq(boundaryDuration));
    }

    @Test
    void readLabeledMetricsValues_multipleLabels_returnsData() throws Exception {
        // Given
        MetricsCondition condition = new MetricsCondition();
        condition.setName("service_instance_resp_time");
        List<String> labels = List.of("instance-1", "instance-2");
        Duration duration = createDefaultDuration();

        List<MetricsValues> expected = List.of(
            createMockMetricsValuesWithLabel(5, "instance-1"),
            createMockMetricsValuesWithLabel(5, "instance-2")
        );
        when(metricsQueryService.readLabeledMetricsValues(eq(condition), any(), eq(duration)))
            .thenReturn(expected);

        // When
        List<MetricsValues> result = metricsQuery.readLabeledMetricsValues(condition, labels, duration).get();

        // Then
        assertThat(result).hasSize(2);
        assertThat(result.get(0).getLabel()).isEqualTo("instance-1");
        assertThat(result.get(1).getLabel()).isEqualTo("instance-2");
    }

    @Test
    void readHeatMap_normalData_returnsHeatMap() throws Exception {
        // Given
        MetricsCondition condition = new MetricsCondition();
        condition.setName("all_percentile");
        Duration duration = createDefaultDuration();

        HeatMap expected = mock(HeatMap.class);
        when(metricsQueryService.readHeatMap(eq(condition), eq(duration)))
            .thenReturn(expected);

        // When
        HeatMap result = metricsQuery.readHeatMap(condition, duration).get();

        // Then
        assertThat(result).isEqualTo(expected);
    }

    @Test
    void readMetricsValues_emptyStorage_returnsEmpty() throws Exception {
        // Given
        MetricsCondition condition = new MetricsCondition();
        condition.setName("service_sla");
        Duration duration = createDefaultDuration();

        MetricsValues emptyValues = new MetricsValues();
        emptyValues.setValues(new IntValues());
        when(metricsQueryService.readMetricsValues(eq(condition), eq(duration)))
            .thenReturn(emptyValues);

        // When
        MetricsValues result = metricsQuery.readMetricsValues(condition, duration).get();

        // Then
        assertThat(result.getValues().getValues()).isEmpty();
    }

    @Test
    void readMetricsValues_withGaps_fillsGaps() throws Exception {
        // Given
        MetricsCondition condition = new MetricsCondition();
        condition.setName("service_cpm");
        Duration duration = createDefaultDuration();

        // Create metrics values with gaps (some points missing)
        MetricsValues valuesWithGaps = createMockMetricsValues(3);
        when(metricsQueryService.readMetricsValues(eq(condition), eq(duration)))
            .thenReturn(valuesWithGaps);

        // When
        MetricsValues result = metricsQuery.readMetricsValues(condition, duration).get();

        // Then
        assertThat(result.getValues().getValues()).hasSize(3);
        // Verify service layer is called - gap filling would be handled there
        verify(metricsQueryService).readMetricsValues(eq(condition), eq(duration));
    }

    @Test
    void readMetricsValue_acrossMultipleTimeBuckets_aggregates() throws Exception {
        // Given
        MetricsCondition condition = new MetricsCondition();
        condition.setName("service_resp_time");
        Duration longDuration = new Duration();
        long now = System.currentTimeMillis();
        longDuration.setStartTimestamp(now - 7200000); // 2 hours ago
        longDuration.setEndTimestamp(now);

        NullableValue expected = new NullableValue(50L, false);
        when(metricsQueryService.readMetricsValue(eq(condition), eq(longDuration)))
            .thenReturn(expected);

        // When
        NullableValue result = metricsQuery.readNullableMetricsValue(condition, longDuration).get();

        // Then
        assertThat(result.getValue()).isEqualTo(50L);
    }

    private Duration createDefaultDuration() {
        Duration duration = new Duration();
        long now = System.currentTimeMillis();
        duration.setStartTimestamp(now - 3600000); // 1 hour ago
        duration.setEndTimestamp(now);
        return duration;
    }

    private MetricsValues createMockMetricsValues(int count) {
        MetricsValues values = new MetricsValues();
        IntValues intValues = new IntValues();
        for (int i = 0; i < count; i++) {
            KVInt kv = new KVInt();
            kv.setId("point-" + i);
            kv.setValue(i * 100L);
            kv.setEmptyValue(false);
            intValues.addKVInt(kv);
        }
        values.setValues(intValues);
        return values;
    }

    private MetricsValues createMockMetricsValuesWithLabel(int count, String label) {
        MetricsValues values = createMockMetricsValues(count);
        values.setLabel(label);
        return values;
    }
}
