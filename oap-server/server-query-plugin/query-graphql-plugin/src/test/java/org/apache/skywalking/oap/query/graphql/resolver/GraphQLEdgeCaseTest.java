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

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.apache.skywalking.oap.server.core.query.input.Duration;
import org.apache.skywalking.oap.server.core.query.input.TraceQueryCondition;
import org.apache.skywalking.oap.server.core.query.type.TraceBrief;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Comprehensive edge case tests for GraphQL query resolvers.
 * These tests cover various boundary conditions, empty states, and potential issues.
 */
class GraphQLEdgeCaseTest extends GraphQLQueryTestBase {

    private TraceQuery traceQuery;
    private MetricsQuery metricsQuery;
    private TopologyQuery topologyQuery;

    @BeforeEach
    public void setup() {
        traceQuery = new TraceQuery(moduleManager);
        metricsQuery = new MetricsQuery(moduleManager);
        topologyQuery = new TopologyQuery(moduleManager);
    }

    // ==================== Edge Case 1: startTime == endTime ====================
    @Test
    void test_exactTimeBoundary_startEqualsEnd() throws Exception {
        // Given: Query with start == end
        Duration exactDuration = new Duration();
        long exactTime = System.currentTimeMillis();
        exactDuration.setStartTimestamp(exactTime);
        exactDuration.setEndTimestamp(exactTime);

        TraceBrief expected = new TraceBrief();
        when(traceQueryService.queryBasicTraces(
            any(), any(), any(), any(), anyInt(), anyInt(), any(), any(), any(), eq(exactDuration)
        )).thenReturn(expected);

        TraceQueryCondition condition = new TraceQueryCondition();
        condition.setQueryDuration(exactDuration);

        // When
        TraceBrief result = traceQuery.queryBasicTraces(condition, false).get();

        // Then
        assertThat(result).isEqualTo(expected);
        verify(traceQueryService).queryBasicTraces(
            any(), any(), any(), any(), anyInt(), anyInt(), any(), any(), any(), eq(exactDuration)
        );
    }

    // ==================== Edge Case 2: Storage returns null instead of empty list ====================
    @Test
    void test_nullStorageResponse_handledGracefully() throws Exception {
        // Given: Storage returns null
        when(traceQueryService.queryBasicTraces(
            any(), any(), any(), any(), anyInt(), anyInt(), any(), any(), any(), any()
        )).thenReturn(null);

        TraceQueryCondition condition = new TraceQueryCondition();
        condition.setQueryDuration(createDefaultDuration());

        // When
        TraceBrief result = traceQuery.queryBasicTraces(condition, false).get();

        // Then
        assertThat(result).isNull();
        // Verify null is propagated (resolver doesn't crash)
        verify(traceQueryService).queryBasicTraces(
            any(), any(), any(), any(), anyInt(), anyInt(), any(), any(), any(), any()
        );
    }

    // ==================== Edge Case 3: Trace exists but endpoint is filtered ====================
    @Test
    void test_traceFilteredByEndpoint_returnsEmpty() throws Exception {
        // Given: Query with non-existent endpoint
        String nonExistentEndpoint = "non-existent-endpoint-id";
        TraceBrief emptyResult = new TraceBrief();
        emptyResult.setTraces(Collections.emptyList());

        when(traceQueryService.queryBasicTraces(
            any(), any(), eq(nonExistentEndpoint), any(), anyInt(), anyInt(), any(), any(), any(), any()
        )).thenReturn(emptyResult);

        TraceQueryCondition condition = new TraceQueryCondition();
        condition.setQueryDuration(createDefaultDuration());
        condition.setEndpointId(nonExistentEndpoint);

        // When
        TraceBrief result = traceQuery.queryBasicTraces(condition, false).get();

        // Then
        assertThat(result.getTraces()).isEmpty();
    }

    // ==================== Edge Case 4: Service instance deleted but metrics still exist ====================
    @Test
    void test_deletedInstanceMetrics_stillReturned() throws Exception {
        // This is more of a storage layer concern, but we can test that resolver
        // doesn't crash when receiving metrics for deleted instance
        org.apache.skywalking.oap.server.core.query.input.MetricsCondition condition =
            new org.apache.skywalking.oap.server.core.query.input.MetricsCondition();
        condition.setName("service_instance_resp_time");

        org.apache.skywalking.oap.server.core.query.type.MetricsValues values =
            new org.apache.skywalking.oap.server.core.query.type.MetricsValues();
        values.setLabel("deleted-instance");

        when(metricsQueryService.readMetricsValues(eq(condition), any()))
            .thenReturn(values);

        // When
        org.apache.skywalking.oap.server.core.query.type.MetricsValues result =
            metricsQuery.readMetricsValues(condition, createDefaultDuration()).get();

        // Then
        assertThat(result.getLabel()).isEqualTo("deleted-instance");
    }

    // ==================== Edge Case 5: Very large time range ====================
    @Test
    void test_veryLargeTimeRange_worksCorrectly() throws Exception {
        // Given: 1 year time range
        Duration largeDuration = new Duration();
        long now = System.currentTimeMillis();
        largeDuration.setStartTimestamp(now - 31536000000L); // 1 year ago
        largeDuration.setEndTimestamp(now);

        TraceBrief expected = new TraceBrief();
        when(traceQueryService.queryBasicTraces(
            any(), any(), any(), any(), anyInt(), anyInt(), any(), any(), any(), eq(largeDuration)
        )).thenReturn(expected);

        TraceQueryCondition condition = new TraceQueryCondition();
        condition.setQueryDuration(largeDuration);

        // When
        TraceBrief result = traceQuery.queryBasicTraces(condition, false).get();

        // Then
        assertThat(result).isEqualTo(expected);
    }

    // ==================== Edge Case 6: Partial data, some fields missing ====================
    @Test
    void test_partialDataMissingFields_stillProcessed() throws Exception {
        // Test that resolver can handle partially complete data
        // This would be tested more thoroughly in service layer
        org.apache.skywalking.oap.server.core.query.type.Topology partialTopology =
            new org.apache.skywalking.oap.server.core.query.type.Topology();

        // Add nodes without some fields
        org.apache.skywalking.oap.server.core.query.type.Node node =
            new org.apache.skywalking.oap.server.core.query.type.Node();
        node.setId("node-1");
        // name and type intentionally not set
        partialTopology.getNodes().add(node);

        when(topologyQueryService.getGlobalTopology(any(), any()))
            .thenReturn(partialTopology);

        // When
        org.apache.skywalking.oap.server.core.query.type.Topology result =
            topologyQuery.getGlobalTopology(createDefaultDuration(), null, false).get();

        // Then
        assertThat(result.getNodes()).hasSize(1);
        assertThat(result.getNodes().get(0).getId()).isEqualTo("node-1");
    }

    // ==================== Edge Case 7: Out-of-order data ====================
    @Test
    void test_outOfOrderData_handledByServiceLayer() throws Exception {
        // Resolver doesn't handle ordering, this is delegated to service/storage layer
        // But we can verify resolver passes through data correctly
        org.apache.skywalking.oap.server.core.query.type.MetricsValues unorderedValues =
            new org.apache.skywalking.oap.server.core.query.type.MetricsValues();
        org.apache.skywalking.oap.server.core.query.type.IntValues intValues =
            new org.apache.skywalking.oap.server.core.query.type.IntValues();

        // Add points in reverse order
        for (int i = 10; i > 0; i--) {
            org.apache.skywalking.oap.server.core.query.type.KVInt kv =
                new org.apache.skywalking.oap.server.core.query.type.KVInt();
            kv.setId("point-" + i);
            kv.setValue((long) i);
            intValues.addKVInt(kv);
        }
        unorderedValues.setValues(intValues);

        when(metricsQueryService.readMetricsValues(any(), any()))
            .thenReturn(unorderedValues);

        // When
        org.apache.skywalking.oap.server.core.query.type.MetricsValues result =
            metricsQuery.readMetricsValues(
                new org.apache.skywalking.oap.server.core.query.input.MetricsCondition(),
                createDefaultDuration()
            ).get();

        // Then
        assertThat(result.getValues().getValues()).hasSize(10);
        // Resolver should preserve order (service layer would sort if needed)
        assertThat(result.getValues().getValues().get(0).getId()).isEqualTo("point-10");
    }

    // ==================== Edge Case 8: Future time query ====================
    @Test
    void test_futureTimeQuery_returnsEmpty() throws Exception {
        // Given: Query in the future
        Duration futureDuration = new Duration();
        long now = System.currentTimeMillis();
        futureDuration.setStartTimestamp(now + 3600000); // 1 hour from now
        futureDuration.setEndTimestamp(now + 7200000);  // 2 hours from now

        TraceBrief emptyResult = new TraceBrief();
        when(traceQueryService.queryBasicTraces(
            any(), any(), any(), any(), anyInt(), anyInt(), any(), any(), any(), eq(futureDuration)
        )).thenReturn(emptyResult);

        TraceQueryCondition condition = new TraceQueryCondition();
        condition.setQueryDuration(futureDuration);

        // When
        TraceBrief result = traceQuery.queryBasicTraces(condition, false).get();

        // Then
        assertThat(result.getTraces()).isEmpty();
    }

    // ==================== Edge Case 9: Very short time range (1ms) ====================
    @Test
    void test_veryShortTimeRange_1ms() throws Exception {
        Duration shortDuration = new Duration();
        long now = System.currentTimeMillis();
        shortDuration.setStartTimestamp(now);
        shortDuration.setEndTimestamp(now + 1); // 1ms later

        when(topologyQueryService.getGlobalTopology(eq(shortDuration), any()))
            .thenReturn(new org.apache.skywalking.oap.server.core.query.type.Topology());

        // When
        topologyQuery.getGlobalTopology(shortDuration, null, false).get();

        // Then
        verify(topologyQueryService).getGlobalTopology(eq(shortDuration), any());
    }

    // ==================== Edge Case 10: Multiple empty responses in sequence ====================
    @Test
    void test_multipleEmptyResponses_stable() throws Exception {
        // Given: Multiple calls all return empty
        TraceBrief empty = new TraceBrief();
        when(traceQueryService.queryBasicTraces(
            any(), any(), any(), any(), anyInt(), anyInt(), any(), any(), any(), any()
        )).thenReturn(empty);

        TraceQueryCondition condition = new TraceQueryCondition();
        condition.setQueryDuration(createDefaultDuration());

        // When: Multiple calls
        List<TraceBrief> results = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            results.add(traceQuery.queryBasicTraces(condition, false).get());
        }

        // Then: All should be empty and consistent
        assertThat(results).allMatch(r -> r.getTraces().isEmpty());
    }

    private Duration createDefaultDuration() {
        Duration duration = new Duration();
        long now = System.currentTimeMillis();
        duration.setStartTimestamp(now - 3600000);
        duration.setEndTimestamp(now);
        return duration;
    }
}
