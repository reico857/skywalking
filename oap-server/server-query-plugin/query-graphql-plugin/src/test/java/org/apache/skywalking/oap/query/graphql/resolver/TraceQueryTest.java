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

import java.util.Collections;
import org.apache.skywalking.oap.server.core.CoreModule;
import org.apache.skywalking.oap.server.core.query.TagAutoCompleteQueryService;
import org.apache.skywalking.oap.server.core.query.TraceQueryService;
import org.apache.skywalking.oap.server.core.query.input.Duration;
import org.apache.skywalking.oap.server.core.query.input.TraceQueryCondition;
import org.apache.skywalking.oap.server.core.query.type.Pagination;
import org.apache.skywalking.oap.server.core.query.type.QueryOrder;
import org.apache.skywalking.oap.server.core.query.type.TraceBrief;
import org.apache.skywalking.oap.server.core.query.type.TraceState;
import org.apache.skywalking.oap.server.core.query.enumeration.Step;
import org.apache.skywalking.oap.server.library.module.ModuleManager;
import org.apache.skywalking.oap.server.library.module.ModuleProviderHolder;
import org.apache.skywalking.oap.server.library.module.ModuleServiceHolder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TraceQueryTest {
    @Mock
    private ModuleManager moduleManager;

    @Mock
    private ModuleProviderHolder providerHolder;

    @Mock
    private ModuleServiceHolder serviceHolder;

    @Mock
    private TraceQueryService traceQueryService;

    @Mock
    private TagAutoCompleteQueryService tagAutoCompleteQueryService;

    private TraceQuery query;

    @BeforeEach
    void setUp() {
        when(moduleManager.find(CoreModule.NAME)).thenReturn(providerHolder);
        when(providerHolder.provider()).thenReturn(serviceHolder);
        when(serviceHolder.getService(TraceQueryService.class)).thenReturn(traceQueryService);
        when(serviceHolder.getService(TagAutoCompleteQueryService.class)).thenReturn(tagAutoCompleteQueryService);
        query = new TraceQuery(moduleManager);
    }

    @Test
    void queryBasicTraces_returnsEmptyStructureWhenServiceReturnsNull() throws Exception {
        when(traceQueryService.queryBasicTraces(
            "service-id",
            "instance-id",
            "endpoint-id",
            "",
            100,
            500,
            TraceState.ERROR,
            QueryOrder.BY_START_TIME,
            pagination(),
            duration(),
            Collections.emptyList())
        ).thenReturn(null);

        TraceQueryCondition condition = new TraceQueryCondition();
        condition.setServiceId("service-id");
        condition.setServiceInstanceId("instance-id");
        condition.setEndpointId("endpoint-id");
        condition.setMinTraceDuration(100);
        condition.setMaxTraceDuration(500);
        condition.setTraceState(TraceState.ERROR);
        condition.setQueryOrder(QueryOrder.BY_START_TIME);
        condition.setPaging(pagination());
        condition.setQueryDuration(duration());
        condition.setTags(Collections.emptyList());

        TraceBrief result = query.queryBasicTraces(condition, false).join();

        assertNotNull(result);
        assertTrue(result.getTraces().isEmpty());
    }

    @Test
    void queryBasicTraces_forwardsServiceAndEndpointFilters() throws Exception {
        TraceBrief traceBrief = new TraceBrief();
        when(traceQueryService.queryBasicTraces(
            "service-id",
            "instance-id",
            "endpoint-id",
            "",
            100,
            500,
            TraceState.SUCCESS,
            QueryOrder.BY_DURATION,
            pagination(),
            duration(),
            Collections.emptyList())
        ).thenReturn(traceBrief);

        TraceQueryCondition condition = new TraceQueryCondition();
        condition.setServiceId("service-id");
        condition.setServiceInstanceId("instance-id");
        condition.setEndpointId("endpoint-id");
        condition.setMinTraceDuration(100);
        condition.setMaxTraceDuration(500);
        condition.setTraceState(TraceState.SUCCESS);
        condition.setQueryOrder(QueryOrder.BY_DURATION);
        condition.setPaging(pagination());
        condition.setQueryDuration(duration());
        condition.setTags(Collections.emptyList());

        TraceBrief result = query.queryBasicTraces(condition, false).join();

        assertEquals(traceBrief, result);
        verify(traceQueryService).queryBasicTraces(
            "service-id",
            "instance-id",
            "endpoint-id",
            "",
            100,
            500,
            TraceState.SUCCESS,
            QueryOrder.BY_DURATION,
            pagination(),
            duration(),
            Collections.emptyList()
        );
    }

    private Duration duration() {
        Duration duration = new Duration();
        duration.setStart("2025-01-01 00:00");
        duration.setEnd("2025-01-01 00:02");
        duration.setStep(Step.MINUTE);
        return duration;
    }

    private Pagination pagination() {
        Pagination pagination = new Pagination();
        pagination.setPageNum(1);
        pagination.setPageSize(10);
        return pagination;
    }
}
