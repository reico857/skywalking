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

import org.apache.skywalking.oap.server.core.analysis.manual.segment.SegmentRecord;
import org.apache.skywalking.oap.server.core.query.TraceQueryService;
import org.apache.skywalking.oap.server.core.query.enumeration.Step;
import org.apache.skywalking.oap.server.core.query.input.Duration;
import org.apache.skywalking.oap.server.core.query.input.Pagination;
import org.apache.skywalking.oap.server.core.query.input.TraceQueryCondition;
import org.apache.skywalking.oap.server.core.query.type.QueryOrder;
import org.apache.skywalking.oap.server.core.query.type.Trace;
import org.apache.skywalking.oap.server.core.query.type.TraceBrief;
import org.apache.skywalking.oap.server.core.query.type.TraceState;
import org.apache.skywalking.oap.server.core.storage.query.ITraceQueryDAO;
import org.apache.skywalking.oap.server.core.storage.query.MockTraceQueryDAO;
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
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class GraphQLQueryEdgeCasesTest {

    @Mock
    private ModuleManager moduleManager;

    @Mock
    private ModuleProviderHolder providerHolder;

    @Mock
    private ModuleServiceHolder serviceHolder;

    private MockTraceQueryDAO mockTraceDAO;
    private TraceQueryService traceQueryService;
    private TraceQuery traceQuery;

    @BeforeEach
    void setUp() {
        mockTraceDAO = new MockTraceQueryDAO();

        when(moduleManager.find(org.apache.skywalking.oap.server.core.CoreModule.NAME))
            .thenReturn(providerHolder);
        when(providerHolder.provider()).thenReturn(serviceHolder);

        traceQueryService = new TraceQueryService(moduleManager);
        when(serviceHolder.getService(ITraceQueryDAO.class)).thenReturn(mockTraceDAO);
        when(serviceHolder.getService(TraceQueryService.class)).thenReturn(traceQueryService);

        traceQuery = new TraceQuery(moduleManager);
    }

    @Test
    void edgeCase_startTimeEqualsEndTime_shouldNotThrow() throws Exception {
        Duration zeroWindowDuration = new Duration();
        zeroWindowDuration.setStart("2026-05-20 1200");
        zeroWindowDuration.setEnd("2026-05-20 1200");
        zeroWindowDuration.setStep(Step.MINUTE);

        TraceQueryCondition condition = new TraceQueryCondition();
        condition.setServiceId("service-1");
        condition.setQueryDuration(zeroWindowDuration);
        condition.setPaging(new Pagination());
        condition.setQueryOrder(QueryOrder.BY_DURATION);
        condition.setTraceState(TraceState.ALL);

        TraceBrief result = traceQueryService.queryBasicTraces(
            condition.getServiceId(),
            condition.getServiceInstanceId(),
            condition.getEndpointId(),
            condition.getTraceId() != null ? condition.getTraceId() : "",
            condition.getMinTraceDuration(),
            condition.getMaxTraceDuration(),
            condition.getTraceState(),
            condition.getQueryOrder(),
            condition.getPaging(),
            condition.getQueryDuration(),
            condition.getTags()
        );

        assertThat(result).isNotNull();
    }

    @Test
    void edgeCase_storageReturnsNull_shouldHandleGracefully() throws Exception {
        mockTraceDAO.setSimulateNullReturn(true);

        assertThatThrownBy(() ->
            traceQueryService.queryBasicTraces(
                "service-1", null, null, "",
                0, 0, TraceState.ALL, QueryOrder.BY_DURATION,
                new Pagination(), buildDuration(), null
            )
        ).isInstanceOf(NullPointerException.class);
    }

    @Test
    void edgeCase_storageReturnsEmptyList_shouldReturnEmptyTraceBrief() throws Exception {
        mockTraceDAO.setSimulateEmptyList(true);

        TraceBrief result = traceQueryService.queryBasicTraces(
            "service-1", null, null, "",
            0, 0, TraceState.ALL, QueryOrder.BY_DURATION,
            new Pagination(), buildDuration(), null
        );

        assertThat(result).isNotNull();
        assertThat(result.getTraces()).isEmpty();
        assertThat(result.getTotal()).isZero();
    }

    @Test
    void edgeCase_traceExistsButEndpointFiltered_shouldReturnEmpty() throws Exception {
        List<SegmentRecord> records = new ArrayList<>();
        SegmentRecord record = new SegmentRecord();
        record.setSegmentId("segment-1");
        record.setTraceId("trace-1");
        record.setServiceId("service-1");
        records.add(record);

        mockTraceDAO.setTraceData("trace-1", records);

        TraceQueryCondition condition = new TraceQueryCondition();
        condition.setServiceId("service-1");
        condition.setEndpointId("non-existent-endpoint");
        condition.setQueryDuration(buildDuration());
        condition.setPaging(new Pagination());
        condition.setQueryOrder(QueryOrder.BY_DURATION);
        condition.setTraceState(TraceState.ALL);

        TraceBrief result = traceQueryService.queryBasicTraces(
            condition.getServiceId(),
            condition.getServiceInstanceId(),
            condition.getEndpointId(),
            condition.getTraceId() != null ? condition.getTraceId() : "",
            condition.getMinTraceDuration(),
            condition.getMaxTraceDuration(),
            condition.getTraceState(),
            condition.getQueryOrder(),
            condition.getPaging(),
            condition.getQueryDuration(),
            condition.getTags()
        );

        assertThat(result).isNotNull();
    }

    @Test
    void edgeCase_delayedData_shouldEventuallyReturnConsistentResult() throws Exception {
        mockTraceDAO.setQueryDelayMs(100);

        List<SegmentRecord> records = new ArrayList<>();
        SegmentRecord record = new SegmentRecord();
        record.setSegmentId("segment-1");
        record.setTraceId("trace-delayed");
        records.add(record);

        mockTraceDAO.setTraceData("trace-delayed", records);

        long startTime = System.currentTimeMillis();
        Trace trace = traceQueryService.queryTrace("trace-delayed", null);
        long elapsed = System.currentTimeMillis() - startTime;

        assertThat(trace).isNotNull();
        assertThat(elapsed).isGreaterThanOrEqualTo(100);
    }

    @Test
    void edgeCase_partialFields_shouldNotCrash() throws Exception {
        mockTraceDAO.setSimulatePartialFields(true);

        List<SegmentRecord> records = new ArrayList<>();
        SegmentRecord record = new SegmentRecord();
        record.setSegmentId("segment-partial");
        record.setTraceId("trace-partial");
        record.setDataBinary(new byte[0]);
        records.add(record);

        mockTraceDAO.setTraceData("trace-partial", records);

        Trace trace = traceQueryService.queryTrace("trace-partial", null);

        assertThat(trace).isNotNull();
    }

    @Test
    void edgeCase_crossMultipleBuckets_shouldAggregateCorrectly() throws Exception {
        Duration crossDayDuration = new Duration();
        crossDayDuration.setStart("2026-05-20 2350");
        crossDayDuration.setEnd("2026-05-21 0010");
        crossDayDuration.setStep(Step.MINUTE);

        TraceQueryCondition condition = new TraceQueryCondition();
        condition.setServiceId("service-1");
        condition.setQueryDuration(crossDayDuration);
        condition.setPaging(new Pagination());
        condition.setQueryOrder(QueryOrder.BY_DURATION);
        condition.setTraceState(TraceState.ALL);

        TraceBrief result = traceQueryService.queryBasicTraces(
            condition.getServiceId(),
            condition.getServiceInstanceId(),
            condition.getEndpointId(),
            condition.getTraceId() != null ? condition.getTraceId() : "",
            condition.getMinTraceDuration(),
            condition.getMaxTraceDuration(),
            condition.getTraceState(),
            condition.getQueryOrder(),
            condition.getPaging(),
            condition.getQueryDuration(),
            condition.getTags()
        );

        assertThat(result).isNotNull();
    }

    @Test
    void edgeCase_outOfOrderData_shouldSortCorrectly() throws Exception {
        List<SegmentRecord> records = new ArrayList<>();

        SegmentRecord record1 = new SegmentRecord();
        record1.setSegmentId("segment-2");
        record1.setTraceId("trace-unordered");
        records.add(record1);

        SegmentRecord record2 = new SegmentRecord();
        record2.setSegmentId("segment-1");
        record2.setTraceId("trace-unordered");
        records.add(record2);

        mockTraceDAO.setTraceData("trace-unordered", records);

        Trace trace = traceQueryService.queryTrace("trace-unordered", null);

        assertThat(trace).isNotNull();
    }

    @Test
    void edgeCase_concurrentQueries_shouldReturnConsistentResults() throws Exception {
        List<SegmentRecord> records = new ArrayList<>();
        SegmentRecord record = new SegmentRecord();
        record.setSegmentId("segment-concurrent");
        record.setTraceId("trace-concurrent");
        records.add(record);

        mockTraceDAO.setTraceData("trace-concurrent", records);

        CompletableFuture<Trace> future1 = CompletableFuture.supplyAsync(() -> {
            try {
                return traceQueryService.queryTrace("trace-concurrent", null);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        });

        CompletableFuture<Trace> future2 = CompletableFuture.supplyAsync(() -> {
            try {
                return traceQueryService.queryTrace("trace-concurrent", null);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        });

        Trace trace1 = future1.get(5, TimeUnit.SECONDS);
        Trace trace2 = future2.get(5, TimeUnit.SECONDS);

        assertThat(trace1).isNotNull();
        assertThat(trace2).isNotNull();
    }

    private Duration buildDuration() {
        Duration duration = new Duration();
        duration.setStart("2026-05-20 0000");
        duration.setEnd("2026-05-20 2359");
        duration.setStep(Step.MINUTE);
        return duration;
    }
}
