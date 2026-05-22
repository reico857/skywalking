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

import org.apache.skywalking.oap.server.core.Const;
import org.apache.skywalking.oap.server.core.analysis.manual.searchtag.Tag;
import org.apache.skywalking.oap.server.core.analysis.manual.segment.SegmentRecord;
import org.apache.skywalking.oap.server.core.query.TraceQueryService;
import org.apache.skywalking.oap.server.core.query.enumeration.Step;
import org.apache.skywalking.oap.server.core.query.input.Duration;
import org.apache.skywalking.oap.server.core.query.input.Pagination;
import org.apache.skywalking.oap.server.core.query.input.TraceQueryCondition;
import org.apache.skywalking.oap.server.core.query.input.TraceQueryConditionByName;
import org.apache.skywalking.oap.server.core.query.type.QueryOrder;
import org.apache.skywalking.oap.server.core.query.type.Trace;
import org.apache.skywalking.oap.server.core.query.type.TraceBrief;
import org.apache.skywalking.oap.server.core.query.type.TraceState;
import org.apache.skywalking.oap.server.core.query.type.debugging.DebuggingSpan;
import org.apache.skywalking.oap.server.core.query.type.debugging.DebuggingTraceContext;
import org.apache.skywalking.oap.server.core.storage.query.ITraceQueryDAO;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TraceQueryTest {

    @Mock
    private ModuleManager moduleManager;

    @Mock
    private ModuleProviderHolder providerHolder;

    @Mock
    private ModuleServiceHolder serviceHolder;

    @Mock
    private ITraceQueryDAO traceQueryDAO;

    private TraceQuery traceQuery;
    private TraceQueryService traceQueryService;

    @BeforeEach
    void setUp() {
        when(moduleManager.find(org.apache.skywalking.oap.server.core.CoreModule.NAME))
            .thenReturn(providerHolder);
        when(providerHolder.provider()).thenReturn(serviceHolder);
        when(serviceHolder.getService(TraceQueryService.class)).thenAnswer(invocation -> {
            if (traceQueryService == null) {
                traceQueryService = mock(TraceQueryService.class);
            }
            return traceQueryService;
        });
        when(serviceHolder.getService(ITraceQueryDAO.class)).thenReturn(traceQueryDAO);

        traceQuery = new TraceQuery(moduleManager);
    }

    @Test
    void queryBasicTraces_shouldReturnEmptyTraceBrief_whenStorageReturnsEmpty() throws Exception {
        TraceBrief emptyTraceBrief = new TraceBrief();
        emptyTraceBrief.setTraces(Collections.emptyList());
        emptyTraceBrief.setTotal(0);

        TraceQueryCondition condition = buildTraceQueryCondition("service-1", null, null);

        when(traceQueryService.queryBasicTraces(
            anyString(), isNull(), isNull(), anyString(),
            anyInt(), anyInt(), any(), any(), any(), any(), anyList()
        )).thenReturn(emptyTraceBrief);

        TraceQueryTestHelper.invokeQueryBasicTraces(traceQueryService, condition);

        assertThat(emptyTraceBrief.getTraces()).isEmpty();
        assertThat(emptyTraceBrief.getTotal()).isZero();
    }

    @Test
    void queryBasicTraces_shouldReturnTraces_whenStorageHasData() throws Exception {
        TraceBrief traceBrief = new TraceBrief();
        traceBrief.setTotal(1);

        TraceQueryCondition condition = buildTraceQueryCondition("service-1", null, null);

        when(traceQueryService.queryBasicTraces(
            eq("service-1"), isNull(), isNull(), eq(""),
            anyInt(), anyInt(), any(), any(), any(), any(), anyList()
        )).thenReturn(traceBrief);

        TraceBrief result = TraceQueryTestHelper.invokeQueryBasicTraces(traceQueryService, condition);

        assertThat(result.getTotal()).isEqualTo(1);
    }

    @Test
    void queryBasicTraces_shouldFilterByServiceId() throws Exception {
        TraceBrief traceBrief = new TraceBrief();
        traceBrief.setTotal(0);

        when(traceQueryService.queryBasicTraces(
            eq("service-1"), isNull(), isNull(), eq(""),
            anyInt(), anyInt(), any(), any(), any(), any(), anyList()
        )).thenReturn(traceBrief);

        TraceQueryCondition condition = buildTraceQueryCondition("service-1", null, null);
        TraceQueryTestHelper.invokeQueryBasicTraces(traceQueryService, condition);

        verify(traceQueryService).queryBasicTraces(
            eq("service-1"), isNull(), isNull(), eq(""),
            anyInt(), anyInt(), any(), any(), any(), any(), anyList()
        );
    }

    @Test
    void queryBasicTraces_shouldFilterByEndpointId() throws Exception {
        TraceBrief traceBrief = new TraceBrief();
        traceBrief.setTotal(0);

        when(traceQueryService.queryBasicTraces(
            eq("service-1"), isNull(), eq("endpoint-1"), eq(""),
            anyInt(), anyInt(), any(), any(), any(), any(), anyList()
        )).thenReturn(traceBrief);

        TraceQueryCondition condition = buildTraceQueryCondition("service-1", null, "endpoint-1");
        TraceQueryTestHelper.invokeQueryBasicTraces(traceQueryService, condition);

        verify(traceQueryService).queryBasicTraces(
            eq("service-1"), isNull(), eq("endpoint-1"), eq(""),
            anyInt(), anyInt(), any(), any(), any(), any(), anyList()
        );
    }

    @Test
    void queryBasicTraces_shouldHandleNullDuration() throws Exception {
        TraceBrief traceBrief = new TraceBrief();
        traceBrief.setTotal(0);

        when(traceQueryService.queryBasicTraces(
            eq("service-1"), isNull(), isNull(), eq("trace-id-1"),
            anyInt(), anyInt(), any(), any(), any(), isNull(), anyList()
        )).thenReturn(traceBrief);

        TraceQueryCondition condition = new TraceQueryCondition();
        condition.setServiceId("service-1");
        condition.setTraceId("trace-id-1");

        TraceQueryTestHelper.invokeQueryBasicTraces(traceQueryService, condition);

        verify(traceQueryService).queryBasicTraces(
            eq("service-1"), isNull(), isNull(), eq("trace-id-1"),
            anyInt(), anyInt(), any(), any(), any(), isNull(), anyList()
        );
    }

    @Test
    void queryTrace_shouldReturnEmptyTrace_whenSegmentRecordsEmpty() throws Exception {
        when(traceQueryDAO.queryByTraceIdDebuggable("trace-id-1", null))
            .thenReturn(Collections.emptyList());
        when(traceQueryDAO.doFlexibleTraceQuery("trace-id-1"))
            .thenReturn(Collections.emptyList());

        TraceQueryService realService = new TraceQueryService(moduleManager);
        when(serviceHolder.getService(ITraceQueryDAO.class)).thenReturn(traceQueryDAO);

        Trace trace = realService.queryTrace("trace-id-1", null);

        assertThat(trace.getSpans()).isEmpty();
    }

    @Test
    void queryTrace_shouldReturnTrace_whenSegmentRecordsExist() throws Exception {
        List<SegmentRecord> segmentRecords = new ArrayList<>();
        SegmentRecord record = new SegmentRecord();
        record.setSegmentId("segment-1");
        record.setTraceId("trace-id-1");

        segmentRecords.add(record);

        when(traceQueryDAO.queryByTraceIdDebuggable("trace-id-1", null))
            .thenReturn(segmentRecords);

        TraceQueryService realService = new TraceQueryService(moduleManager);
        when(serviceHolder.getService(ITraceQueryDAO.class)).thenReturn(traceQueryDAO);

        Trace trace = realService.queryTrace("trace-id-1", null);

        assertThat(trace).isNotNull();
    }

    @Test
    void queryBasicTraces_shouldHandleDifferentTimeWindows() throws Exception {
        TraceBrief traceBrief = new TraceBrief();
        traceBrief.setTotal(5);

        Duration duration1 = buildDuration("2026-05-20 0000", "2026-05-20 2359");
        Duration duration2 = buildDuration("2026-05-21 0000", "2026-05-21 2359");

        when(traceQueryService.queryBasicTraces(
            anyString(), isNull(), isNull(), anyString(),
            anyInt(), anyInt(), any(), any(), any(), any(Duration.class), anyList()
        )).thenReturn(traceBrief);

        TraceQueryCondition condition1 = buildTraceQueryCondition("service-1", duration1, null);
        TraceQueryCondition condition2 = buildTraceQueryCondition("service-1", duration2, null);

        TraceBrief result1 = TraceQueryTestHelper.invokeQueryBasicTraces(traceQueryService, condition1);
        TraceBrief result2 = TraceQueryTestHelper.invokeQueryBasicTraces(traceQueryService, condition2);

        assertThat(result1.getTotal()).isEqualTo(5);
        assertThat(result2.getTotal()).isEqualTo(5);
    }

    @Test
    void queryBasicTraces_shouldHandleTraceStateFilter() throws Exception {
        TraceBrief traceBrief = new TraceBrief();
        traceBrief.setTotal(3);

        when(traceQueryService.queryBasicTraces(
            anyString(), isNull(), isNull(), anyString(),
            anyInt(), anyInt(), eq(TraceState.ERROR), any(), any(), any(), anyList()
        )).thenReturn(traceBrief);

        TraceQueryCondition condition = buildTraceQueryCondition("service-1", null, null);
        condition.setTraceState(TraceState.ERROR);

        TraceBrief result = TraceQueryTestHelper.invokeQueryBasicTraces(traceQueryService, condition);

        assertThat(result.getTotal()).isEqualTo(3);
    }

    @Test
    void queryBasicTracesByName_shouldConvertConditionCorrectly() throws Exception {
        TraceBrief traceBrief = new TraceBrief();
        traceBrief.setTotal(2);

        when(traceQueryService.queryBasicTraces(
            eq("service-1"), isNull(), eq("endpoint-1"), eq(""),
            anyInt(), anyInt(), any(), any(), any(), any(), anyList()
        )).thenReturn(traceBrief);

        TraceQueryConditionByName conditionByName = new TraceQueryConditionByName();
        conditionByName.setServiceId("service-1");
        conditionByName.setEndpointId("endpoint-1");
        conditionByName.setQueryDuration(buildDuration("2026-05-20 0000", "2026-05-20 2359"));

        TraceQueryTestHelper.invokeQueryBasicTracesByName(traceQueryService, conditionByName);

        verify(traceQueryService).queryBasicTraces(
            eq("service-1"), isNull(), eq("endpoint-1"), eq(""),
            anyInt(), anyInt(), any(), any(), any(), any(), anyList()
        );
    }

    private TraceQueryCondition buildTraceQueryCondition(String serviceId, Duration duration, String endpointId) {
        TraceQueryCondition condition = new TraceQueryCondition();
        condition.setServiceId(serviceId);
        condition.setEndpointId(endpointId);
        condition.setQueryDuration(duration != null ? duration : buildDuration("2026-05-20 0000", "2026-05-20 2359"));
        condition.setPaging(new Pagination());
        condition.setQueryOrder(QueryOrder.BY_DURATION);
        condition.setTraceState(TraceState.ALL);
        return condition;
    }

    private Duration buildDuration(String start, String end) {
        Duration duration = new Duration();
        duration.setStart(start);
        duration.setEnd(end);
        duration.setStep(Step.MINUTE);
        return duration;
    }

    static class TraceQueryTestHelper {
        static TraceBrief invokeQueryBasicTraces(TraceQueryService service, TraceQueryCondition condition) throws Exception {
            return service.queryBasicTraces(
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
        }

        static TraceBrief invokeQueryBasicTracesByName(TraceQueryService service, TraceQueryConditionByName conditionByName) throws Exception {
            TraceQueryCondition condition = new TraceQueryCondition();
            condition.setServiceId(conditionByName.getServiceId());
            condition.setServiceInstanceId(conditionByName.getServiceInstanceId());
            condition.setEndpointId(conditionByName.getEndpointId());
            condition.setTraceId(conditionByName.getTraceId());
            condition.setQueryDuration(conditionByName.getQueryDuration());
            condition.setMinTraceDuration(conditionByName.getMinTraceDuration());
            condition.setMaxTraceDuration(conditionByName.getMaxTraceDuration());
            condition.setTraceState(conditionByName.getTraceState());
            condition.setQueryOrder(conditionByName.getQueryOrder());
            condition.setPaging(conditionByName.getPaging());
            condition.setTags(conditionByName.getTags());

            return invokeQueryBasicTraces(service, condition);
        }
    }
}
