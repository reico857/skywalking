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
import java.util.Collections;
import java.util.List;
import org.apache.skywalking.oap.server.core.analysis.manual.searchtag.Tag;
import org.apache.skywalking.oap.server.core.query.TraceQueryService;
import org.apache.skywalking.oap.server.core.query.input.Duration;
import org.apache.skywalking.oap.server.core.query.input.Pagination;
import org.apache.skywalking.oap.server.core.query.input.TraceQueryCondition;
import org.apache.skywalking.oap.server.core.query.type.QueryOrder;
import org.apache.skywalking.oap.server.core.query.type.Trace;
import org.apache.skywalking.oap.server.core.query.type.TraceBrief;
import org.apache.skywalking.oap.server.core.query.type.TraceState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class TraceQueryTest extends GraphQLQueryTestBase {

    private TraceQuery traceQuery;

    @BeforeEach
    public void setup() {
        traceQuery = new TraceQuery(moduleManager);
    }

    @Test
    void queryBasicTraces_normalData_returnsTraces() throws Exception {
        // Given
        TraceBrief expectedBrief = mock(TraceBrief.class);
        when(traceQueryService.queryBasicTraces(
            any(), any(), any(), any(), anyInt(), anyInt(), any(), any(), any(), any()
        )).thenReturn(expectedBrief);

        TraceQueryCondition condition = createMockCondition();

        // When
        TraceBrief result = traceQuery.queryBasicTraces(condition, false).get();

        // Then
        assertThat(result).isEqualTo(expectedBrief);
        verify(traceQueryService).queryBasicTraces(
            any(), any(), any(), any(), anyInt(), anyInt(), any(), any(), any(), any()
        );
    }

    @Test
    void queryBasicTraces_emptyStorage_returnsEmptyList() throws Exception {
        // Given
        TraceBrief emptyBrief = new TraceBrief();
        emptyBrief.setTraces(Collections.emptyList());
        when(traceQueryService.queryBasicTraces(
            any(), any(), any(), any(), anyInt(), anyInt(), any(), any(), any(), any()
        )).thenReturn(emptyBrief);

        TraceQueryCondition condition = createMockCondition();

        // When
        TraceBrief result = traceQuery.queryBasicTraces(condition, false).get();

        // Then
        assertThat(result.getTraces()).isEmpty();
    }

    @Test
    void queryBasicTraces_singleTrace_returnsTrace() throws Exception {
        // Given
        TraceBrief brief = new TraceBrief();
        brief.getTraces().add(mock(org.apache.skywalking.oap.server.core.query.type.TraceBrief.Trace.class));
        when(traceQueryService.queryBasicTraces(
            any(), any(), any(), any(), anyInt(), anyInt(), any(), any(), any(), any()
        )).thenReturn(brief);

        TraceQueryCondition condition = createMockCondition();

        // When
        TraceBrief result = traceQuery.queryBasicTraces(condition, false).get();

        // Then
        assertThat(result.getTraces()).hasSize(1);
    }

    @Test
    void queryBasicTraces_withServiceFilter_usesCorrectParams() throws Exception {
        // Given
        String serviceId = "service-123";
        TraceBrief brief = new TraceBrief();
        when(traceQueryService.queryBasicTraces(
            eq(serviceId), any(), any(), any(), anyInt(), anyInt(), any(), any(), any(), any()
        )).thenReturn(brief);

        TraceQueryCondition condition = createMockCondition();
        condition.setServiceId(serviceId);

        // When
        traceQuery.queryBasicTraces(condition, false).get();

        // Then
        verify(traceQueryService).queryBasicTraces(
            eq(serviceId), any(), any(), any(), anyInt(), anyInt(), any(), any(), any(), any()
        );
    }

    @Test
    void queryBasicTraces_withEndpointFilter_usesCorrectParams() throws Exception {
        // Given
        String endpointId = "endpoint-456";
        TraceBrief brief = new TraceBrief();
        when(traceQueryService.queryBasicTraces(
            any(), any(), eq(endpointId), any(), anyInt(), anyInt(), any(), any(), any(), any()
        )).thenReturn(brief);

        TraceQueryCondition condition = createMockCondition();
        condition.setEndpointId(endpointId);

        // When
        traceQuery.queryBasicTraces(condition, false).get();

        // Then
        verify(traceQueryService).queryBasicTraces(
            any(), any(), eq(endpointId), any(), anyInt(), anyInt(), any(), any(), any(), any()
        );
    }

    @Test
    void queryTrace_existingTraceId_returnsTrace() throws Exception {
        // Given
        String traceId = "trace-001";
        Trace expectedTrace = mock(Trace.class);
        when(traceQueryService.queryTrace(eq(traceId), any())).thenReturn(expectedTrace);

        // When
        Trace result = traceQuery.queryTrace(traceId, null, false).get();

        // Then
        assertThat(result).isEqualTo(expectedTrace);
        verify(traceQueryService).queryTrace(eq(traceId), any());
    }

    @Test
    void queryTrace_nonExistingTraceId_returnsEmpty() throws Exception {
        // Given
        String traceId = "non-existent";
        when(traceQueryService.queryTrace(eq(traceId), any())).thenReturn(new Trace());

        // When
        Trace result = traceQuery.queryTrace(traceId, null, false).get();

        // Then
        assertThat(result.getSpans()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"2024-01-01 10:00:00", "2024-12-31 23:59:59"})
    void queryBasicTraces_timeBoundary_worksCorrectly(String timeStr) throws Exception {
        // Given
        long time = parseTime(timeStr);
        Duration duration = new Duration();
        duration.setStartTimestamp(time);
        duration.setEndTimestamp(time);

        TraceBrief brief = new TraceBrief();
        when(traceQueryService.queryBasicTraces(
            any(), any(), any(), any(), anyInt(), anyInt(), any(), any(), any(), eq(duration)
        )).thenReturn(brief);

        TraceQueryCondition condition = createMockCondition();
        condition.setQueryDuration(duration);

        // When
        traceQuery.queryBasicTraces(condition, false).get();

        // Then
        verify(traceQueryService).queryBasicTraces(
            any(), any(), any(), any(), anyInt(), anyInt(), any(), any(), any(), eq(duration)
        );
    }

    @Test
    void queryBasicTraces_exactTimeMatch_returnsCorrectTraces() throws Exception {
        // Given
        Duration duration = new Duration();
        long exactTime = System.currentTimeMillis();
        duration.setStartTimestamp(exactTime);
        duration.setEndTimestamp(exactTime);

        TraceBrief brief = new TraceBrief();
        when(traceQueryService.queryBasicTraces(
            any(), any(), any(), any(), anyInt(), anyInt(), any(), any(), any(), eq(duration)
        )).thenReturn(brief);

        TraceQueryCondition condition = createMockCondition();
        condition.setQueryDuration(duration);

        // When
        traceQuery.queryBasicTraces(condition, false).get();

        // Then - Verify start == end case is handled
        verify(traceQueryService).queryBasicTraces(
            any(), any(), any(), any(), anyInt(), anyInt(), any(), any(), any(), eq(duration)
        );
    }

    @Test
    void queryBasicTraces_withTags_filtersCorrectly() throws Exception {
        // Given
        List<Tag> tags = Collections.singletonList(new Tag("key", "value"));
        TraceBrief brief = new TraceBrief();
        when(traceQueryService.queryBasicTraces(
            any(), any(), any(), any(), anyInt(), anyInt(), any(), any(), any(), any(), eq(tags)
        )).thenReturn(brief);

        TraceQueryCondition condition = createMockCondition();
        condition.setTags(tags);

        // When
        traceQuery.queryBasicTraces(condition, false).get();

        // Then
        verify(traceQueryService).queryBasicTraces(
            any(), any(), any(), any(), anyInt(), anyInt(), any(), any(), any(), any(), eq(tags)
        );
    }

    @Test
    void queryBasicTraces_withDurationRange_checksMinMax() throws Exception {
        // Given
        int minDuration = 100;
        int maxDuration = 1000;
        TraceBrief brief = new TraceBrief();
        when(traceQueryService.queryBasicTraces(
            any(), any(), any(), any(), eq(minDuration), eq(maxDuration), any(), any(), any(), any()
        )).thenReturn(brief);

        TraceQueryCondition condition = createMockCondition();
        condition.setMinTraceDuration(minDuration);
        condition.setMaxTraceDuration(maxDuration);

        // When
        traceQuery.queryBasicTraces(condition, false).get();

        // Then
        verify(traceQueryService).queryBasicTraces(
            any(), any(), any(), any(), eq(minDuration), eq(maxDuration), any(), any(), any(), any()
        );
    }

    private TraceQueryCondition createMockCondition() {
        TraceQueryCondition condition = new TraceQueryCondition();
        Duration duration = new Duration();
        duration.setStartTimestamp(System.currentTimeMillis() - 3600000);
        duration.setEndTimestamp(System.currentTimeMillis());
        condition.setQueryDuration(duration);
        condition.setTraceState(TraceState.ALL);
        condition.setQueryOrder(QueryOrder.BY_DURATION);
        condition.setPaging(new Pagination());
        return condition;
    }
}
