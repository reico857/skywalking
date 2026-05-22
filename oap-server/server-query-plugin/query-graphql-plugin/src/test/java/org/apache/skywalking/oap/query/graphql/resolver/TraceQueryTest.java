package org.apache.skywalking.oap.query.graphql.resolver;

import org.apache.skywalking.oap.server.core.CoreModule;
import org.apache.skywalking.oap.server.core.query.TagAutoCompleteQueryService;
import org.apache.skywalking.oap.server.core.query.TraceQueryService;
import org.apache.skywalking.oap.server.core.query.input.Duration;
import org.apache.skywalking.oap.server.core.query.input.TraceQueryCondition;
import org.apache.skywalking.oap.server.core.query.type.Pagination;
import org.apache.skywalking.oap.server.core.query.type.QueryOrder;
import org.apache.skywalking.oap.server.core.query.type.TraceBrief;
import org.apache.skywalking.oap.server.core.query.type.TraceState;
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

import java.util.Collections;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class TraceQueryTest {
    @Mock
    private ModuleManager moduleManager;

    @Mock
    private TraceQueryService traceQueryService;

    @Mock
    private TagAutoCompleteQueryService tagAutoCompleteQueryService;

    private TraceQuery traceQuery;

    @BeforeEach
    public void setup() {
        final ModuleProviderHolder m = mock(ModuleProviderHolder.class);
        when(moduleManager.find(CoreModule.NAME)).thenReturn(m);
        final ModuleServiceHolder s = mock(ModuleServiceHolder.class);
        when(m.provider()).thenReturn(s);
        when(s.getService(TraceQueryService.class)).thenReturn(traceQueryService);
        when(s.getService(TagAutoCompleteQueryService.class)).thenReturn(tagAutoCompleteQueryService);

        traceQuery = new TraceQuery(moduleManager);
    }

    @Test
    public void testQueryBasicTracesNormal() throws Exception {
        TraceQueryCondition condition = new TraceQueryCondition();
        condition.setServiceId("service1");
        condition.setTraceState(TraceState.ALL);
        condition.setQueryOrder(QueryOrder.BY_DURATION);
        condition.setPaging(new Pagination(1, 10));
        condition.setQueryDuration(new Duration());

        TraceBrief mockBrief = new TraceBrief();
        mockBrief.setTotal(1);
        mockBrief.setTraces(Collections.singletonList(new org.apache.skywalking.oap.server.core.query.type.BasicTrace()));

        when(traceQueryService.queryBasicTraces(
            eq("service1"), isNull(), isNull(), eq(""), eq(0), eq(0),
            eq(TraceState.ALL), eq(QueryOrder.BY_DURATION), any(Pagination.class),
            any(Duration.class), isNull()
        )).thenReturn(mockBrief);

        CompletableFuture<TraceBrief> future = traceQuery.queryBasicTraces(condition, false);
        TraceBrief result = future.get();
        assertNotNull(result);
        assertEquals(1, result.getTotal());
        assertFalse(result.getTraces().isEmpty());
    }

    @Test
    public void testQueryBasicTracesEmptyResult() throws Exception {
        // Storage layer returns empty list
        TraceQueryCondition condition = new TraceQueryCondition();
        condition.setQueryDuration(new Duration());
        
        TraceBrief mockBrief = new TraceBrief();
        mockBrief.setTotal(0);
        mockBrief.setTraces(Collections.emptyList());

        when(traceQueryService.queryBasicTraces(
            isNull(), isNull(), isNull(), eq(""), eq(0), eq(0),
            isNull(), isNull(), isNull(), any(Duration.class), isNull()
        )).thenReturn(mockBrief);

        CompletableFuture<TraceBrief> future = traceQuery.queryBasicTraces(condition, false);
        TraceBrief result = future.get();
        assertNotNull(result);
        assertEquals(0, result.getTotal());
        assertTrue(result.getTraces().isEmpty());
    }

    @Test
    public void testQueryBasicTracesNullResult() throws Exception {
        // Simulate storage layer returning null (unstable structure)
        TraceQueryCondition condition = new TraceQueryCondition();
        condition.setQueryDuration(new Duration());
        
        when(traceQueryService.queryBasicTraces(
            isNull(), isNull(), isNull(), eq(""), eq(0), eq(0),
            isNull(), isNull(), isNull(), any(Duration.class), isNull()
        )).thenReturn(null);

        CompletableFuture<TraceBrief> future = traceQuery.queryBasicTraces(condition, false);
        TraceBrief result = future.get();
        assertNull(result); // In GraphQL, if resolver returns null, it might cause missing fields.
    }

    @Test
    public void testQueryBasicTracesWithFilter() throws Exception {
        TraceQueryCondition condition = new TraceQueryCondition();
        condition.setServiceId("service1");
        condition.setEndpointId("endpoint1");
        condition.setQueryDuration(new Duration());

        TraceBrief mockBrief = new TraceBrief();
        mockBrief.setTotal(0);
        mockBrief.setTraces(Collections.emptyList());

        when(traceQueryService.queryBasicTraces(
            eq("service1"), isNull(), eq("endpoint1"), eq(""), eq(0), eq(0),
            isNull(), isNull(), isNull(), any(Duration.class), isNull()
        )).thenReturn(mockBrief);

        CompletableFuture<TraceBrief> future = traceQuery.queryBasicTraces(condition, false);
        TraceBrief result = future.get();
        assertNotNull(result);
        // This validates the trace exists but endpoint filtered (empty return)
        assertTrue(result.getTraces().isEmpty());
    }
}
