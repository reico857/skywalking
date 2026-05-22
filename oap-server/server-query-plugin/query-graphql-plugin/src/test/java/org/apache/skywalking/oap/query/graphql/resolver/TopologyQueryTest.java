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
import org.apache.skywalking.oap.server.core.query.TopologyQueryService;
import org.apache.skywalking.oap.server.core.query.input.Duration;
import org.apache.skywalking.oap.server.core.query.type.Call;
import org.apache.skywalking.oap.server.core.query.type.EndpointTopology;
import org.apache.skywalking.oap.server.core.query.type.Node;
import org.apache.skywalking.oap.server.core.query.type.ProcessTopology;
import org.apache.skywalking.oap.server.core.query.type.ServiceInstanceTopology;
import org.apache.skywalking.oap.server.core.query.type.Topology;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class TopologyQueryTest extends GraphQLQueryTestBase {

    private TopologyQuery topologyQuery;

    @BeforeEach
    public void setup() {
        topologyQuery = new TopologyQuery(moduleManager);
    }

    @Test
    void getGlobalTopology_normalData_returnsTopology() throws Exception {
        // Given
        Duration duration = createDefaultDuration();
        Topology expected = createMockTopology(3, 2);
        when(topologyQueryService.getGlobalTopology(eq(duration), any()))
            .thenReturn(expected);

        // When
        Topology result = topologyQuery.getGlobalTopology(duration, null, false).get();

        // Then
        assertThat(result).isEqualTo(expected);
        assertThat(result.getNodes()).hasSize(3);
        assertThat(result.getCalls()).hasSize(2);
    }

    @Test
    void getGlobalTopology_emptyStorage_returnsEmpty() throws Exception {
        // Given
        Duration duration = createDefaultDuration();
        Topology emptyTopology = new Topology();
        when(topologyQueryService.getGlobalTopology(eq(duration), any()))
            .thenReturn(emptyTopology);

        // When
        Topology result = topologyQuery.getGlobalTopology(duration, null, false).get();

        // Then
        assertThat(result.getNodes()).isEmpty();
        assertThat(result.getCalls()).isEmpty();
    }

    @Test
    void getServiceTopology_singleService_returnsTopology() throws Exception {
        // Given
        String serviceId = "service-123";
        Duration duration = createDefaultDuration();
        Topology expected = createMockTopology(2, 1);
        when(topologyQueryService.getServiceTopology(eq(duration), eq(List.of(serviceId))))
            .thenReturn(expected);

        // When
        Topology result = topologyQuery.getServicesTopology(List.of(serviceId), duration, false).get();

        // Then
        assertThat(result).isEqualTo(expected);
        assertThat(result.getNodes()).hasSize(2);
    }

    @Test
    void getServiceTopology_multipleServices_returnsCompleteTopology() throws Exception {
        // Given
        List<String> serviceIds = List.of("service-1", "service-2", "service-3");
        Duration duration = createDefaultDuration();
        Topology expected = createMockTopology(5, 4);
        when(topologyQueryService.getServiceTopology(eq(duration), eq(serviceIds)))
            .thenReturn(expected);

        // When
        Topology result = topologyQuery.getServicesTopology(serviceIds, duration, false).get();

        // Then
        assertThat(result.getNodes()).hasSize(5);
        assertThat(result.getCalls()).hasSize(4);
    }

    @Test
    void getServiceTopology_shortTimeWindow_returnsCorrectRelations() throws Exception {
        // Given
        List<String> serviceIds = List.of("service-1");
        Duration shortDuration = new Duration();
        long now = System.currentTimeMillis();
        shortDuration.setStartTimestamp(now);
        shortDuration.setEndTimestamp(now + 60000); // 1 minute

        Topology expected = createMockTopology(2, 1);
        when(topologyQueryService.getServiceTopology(eq(shortDuration), eq(serviceIds)))
            .thenReturn(expected);

        // When
        Topology result = topologyQuery.getServicesTopology(serviceIds, shortDuration, false).get();

        // Then
        verify(topologyQueryService).getServiceTopology(eq(shortDuration), eq(serviceIds));
    }

    @Test
    void getServiceInstanceTopology_normalData_returnsInstanceTopology() throws Exception {
        // Given
        String clientServiceId = "service-client";
        String serverServiceId = "service-server";
        Duration duration = createDefaultDuration();
        ServiceInstanceTopology expected = mock(ServiceInstanceTopology.class);
        when(topologyQueryService.getServiceInstanceTopology(
            eq(clientServiceId), eq(serverServiceId), eq(duration)
        )).thenReturn(expected);

        // When
        ServiceInstanceTopology result = topologyQuery.getServiceInstanceTopology(
            clientServiceId, serverServiceId, duration, false
        ).get();

        // Then
        assertThat(result).isEqualTo(expected);
    }

    @Test
    void getEndpointDependencies_normalData_returnsEndpointTopology() throws Exception {
        // Given
        String endpointId = "endpoint-456";
        Duration duration = createDefaultDuration();
        EndpointTopology expected = mock(EndpointTopology.class);
        when(topologyQueryService.getEndpointDependencies(eq(duration), eq(endpointId)))
            .thenReturn(expected);

        // When
        EndpointTopology result = topologyQuery.getEndpointDependencies(endpointId, duration, false).get();

        // Then
        assertThat(result).isEqualTo(expected);
    }

    @Test
    void getProcessTopology_normalData_returnsProcessTopology() throws Exception {
        // Given
        String instanceId = "instance-789";
        Duration duration = createDefaultDuration();
        ProcessTopology expected = mock(ProcessTopology.class);
        when(topologyQueryService.getProcessTopology(eq(instanceId), eq(duration)))
            .thenReturn(expected);

        // When
        ProcessTopology result = topologyQuery.getProcessTopology(instanceId, duration, false).get();

        // Then
        assertThat(result).isEqualTo(expected);
    }

    @Test
    void getGlobalTopology_withLayerFilter_returnsFiltered() throws Exception {
        // Given
        Duration duration = createDefaultDuration();
        String layer = "GENERAL";
        Topology expected = createMockTopology(2, 1);
        when(topologyQueryService.getGlobalTopology(eq(duration), eq(layer)))
            .thenReturn(expected);

        // When
        Topology result = topologyQuery.getGlobalTopology(duration, layer, false).get();

        // Then
        verify(topologyQueryService).getGlobalTopology(eq(duration), eq(layer));
    }

    @Test
    void getServiceTopology_noServices_returnsEmpty() throws Exception {
        // Given
        List<String> emptyServiceIds = Collections.emptyList();
        Duration duration = createDefaultDuration();
        Topology empty = new Topology();
        when(topologyQueryService.getServiceTopology(eq(duration), eq(emptyServiceIds)))
            .thenReturn(empty);

        // When
        Topology result = topologyQuery.getServicesTopology(emptyServiceIds, duration, false).get();

        // Then
        assertThat(result.getNodes()).isEmpty();
        assertThat(result.getCalls()).isEmpty();
    }

    @Test
    void getGlobalTopology_exactTimeMatch_returnsCorrectTopology() throws Exception {
        // Given
        Duration exactDuration = new Duration();
        long exactTime = System.currentTimeMillis();
        exactDuration.setStartTimestamp(exactTime);
        exactDuration.setEndTimestamp(exactTime);
        Topology expected = createMockTopology(2, 1);
        when(topologyQueryService.getGlobalTopology(eq(exactDuration), any()))
            .thenReturn(expected);

        // When
        Topology result = topologyQuery.getGlobalTopology(exactDuration, null, false).get();

        // Then
        verify(topologyQueryService).getGlobalTopology(eq(exactDuration), any());
    }

    private Duration createDefaultDuration() {
        Duration duration = new Duration();
        long now = System.currentTimeMillis();
        duration.setStartTimestamp(now - 3600000); // 1 hour ago
        duration.setEndTimestamp(now);
        return duration;
    }

    private Topology createMockTopology(int nodeCount, int callCount) {
        Topology topology = new Topology();
        List<Node> nodes = new ArrayList<>();
        for (int i = 0; i < nodeCount; i++) {
            Node node = new Node();
            node.setId("node-" + i);
            node.setName("Service " + i);
            node.setType("type");
            nodes.add(node);
        }
        topology.setNodes(nodes);

        List<Call> calls = new ArrayList<>();
        for (int i = 0; i < callCount && i + 1 < nodeCount; i++) {
            Call call = new Call();
            call.setId("call-" + i);
            call.setSource("node-" + i);
            call.setTarget("node-" + (i + 1));
            calls.add(call);
        }
        topology.setCalls(calls);

        return topology;
    }
}
