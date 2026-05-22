package org.apache.skywalking.oap.query.graphql.resolver;

import org.apache.skywalking.oap.server.core.CoreModule;
import org.apache.skywalking.oap.server.core.query.TopologyQueryService;
import org.apache.skywalking.oap.server.core.query.input.Duration;
import org.apache.skywalking.oap.server.core.query.type.EndpointTopology;
import org.apache.skywalking.oap.server.core.query.type.ServiceInstanceTopology;
import org.apache.skywalking.oap.server.core.query.type.Topology;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class TopologyQueryTest {
    @Mock
    private ModuleManager moduleManager;

    @Mock
    private TopologyQueryService topologyQueryService;

    private TopologyQuery topologyQuery;

    @BeforeEach
    public void setup() {
        final ModuleProviderHolder m = mock(ModuleProviderHolder.class);
        when(moduleManager.find(CoreModule.NAME)).thenReturn(m);
        final ModuleServiceHolder s = mock(ModuleServiceHolder.class);
        when(m.provider()).thenReturn(s);
        
        when(s.getService(TopologyQueryService.class)).thenReturn(topologyQueryService);

        topologyQuery = new TopologyQuery(moduleManager);
    }

    @Test
    public void testGetGlobalTopologyNormal() throws Exception {
        Duration duration = new Duration();
        Topology mockTopology = new Topology();
        mockTopology.getNodes().add(new org.apache.skywalking.oap.server.core.query.type.Node());
        mockTopology.getCalls().add(new org.apache.skywalking.oap.server.core.query.type.Call());

        when(topologyQueryService.getGlobalTopology(any(Duration.class), eq("MESH")))
            .thenReturn(mockTopology);

        CompletableFuture<Topology> future = topologyQuery.getGlobalTopology(duration, "MESH", false);
        Topology result = future.get();
        assertNotNull(result);
        assertEquals(1, result.getNodes().size());
        assertEquals(1, result.getCalls().size());
    }

    @Test
    public void testGetGlobalTopologyEmpty() throws Exception {
        Duration duration = new Duration();
        Topology mockTopology = new Topology();

        when(topologyQueryService.getGlobalTopology(any(Duration.class), eq("MESH")))
            .thenReturn(mockTopology);

        CompletableFuture<Topology> future = topologyQuery.getGlobalTopology(duration, "MESH", false);
        Topology result = future.get();
        assertNotNull(result);
        assertTrue(result.getNodes().isEmpty());
        assertTrue(result.getCalls().isEmpty());
    }

    @Test
    public void testGetGlobalTopologyNull() throws Exception {
        Duration duration = new Duration();
        
        // Simulating structure instability
        when(topologyQueryService.getGlobalTopology(any(Duration.class), eq("MESH")))
            .thenReturn(null);

        CompletableFuture<Topology> future = topologyQuery.getGlobalTopology(duration, "MESH", false);
        Topology result = future.get();
        assertNull(result);
    }

    @Test
    public void testGetServiceInstanceTopologyShortWindow() throws Exception {
        Duration duration = new Duration();
        // Short time window
        duration.setStart("2023-01-01 12:00:00");
        duration.setEnd("2023-01-01 12:00:01");
        
        ServiceInstanceTopology mockTopology = new ServiceInstanceTopology();
        // Dropped edges (empty calls)
        mockTopology.getNodes().add(new org.apache.skywalking.oap.server.core.query.type.ServiceInstanceNode());

        when(topologyQueryService.getServiceInstanceTopology(eq("client"), eq("server"), any(Duration.class)))
            .thenReturn(mockTopology);

        CompletableFuture<ServiceInstanceTopology> future = topologyQuery.getServiceInstanceTopology("client", "server", duration, false);
        ServiceInstanceTopology result = future.get();
        assertNotNull(result);
        assertEquals(1, result.getNodes().size());
        assertTrue(result.getCalls().isEmpty());
    }

    @Test
    public void testGetEndpointDependencies() throws Exception {
        Duration duration = new Duration();
        EndpointTopology mockTopology = new EndpointTopology();

        when(topologyQueryService.getEndpointDependencies(any(Duration.class), eq("endpoint1")))
            .thenReturn(mockTopology);

        CompletableFuture<EndpointTopology> future = topologyQuery.getEndpointDependencies("endpoint1", duration, false);
        EndpointTopology result = future.get();
        assertNotNull(result);
    }
}
