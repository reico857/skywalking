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

import org.apache.skywalking.oap.server.core.config.IComponentLibraryCatalogService;
import org.apache.skywalking.oap.server.core.query.MetadataQueryService;
import org.apache.skywalking.oap.server.core.query.ServiceTopologyBuilder;
import org.apache.skywalking.oap.server.core.query.TopologyQueryService;
import org.apache.skywalking.oap.server.core.query.enumeration.Step;
import org.apache.skywalking.oap.server.core.query.input.Duration;
import org.apache.skywalking.oap.server.core.query.type.Call;
import org.apache.skywalking.oap.server.core.query.type.EndpointTopology;
import org.apache.skywalking.oap.server.core.query.type.Node;
import org.apache.skywalking.oap.server.core.query.type.ServiceInstanceTopology;
import org.apache.skywalking.oap.server.core.query.type.Topology;
import org.apache.skywalking.oap.server.core.source.DetectPoint;
import org.apache.skywalking.oap.server.core.storage.StorageModule;
import org.apache.skywalking.oap.server.core.storage.model.StorageModels;
import org.apache.skywalking.oap.server.core.storage.query.ITopologyQueryDAO;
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
class TopologyQueryTest {

    @Mock
    private ModuleManager moduleManager;

    @Mock
    private ModuleProviderHolder coreProviderHolder;

    @Mock
    private ModuleServiceHolder coreServiceHolder;

    @Mock
    private ModuleProviderHolder storageProviderHolder;

    @Mock
    private ModuleServiceHolder storageServiceHolder;

    @Mock
    private ITopologyQueryDAO topologyQueryDAO;

    @Mock
    private StorageModels storageModels;

    @Mock
    private IComponentLibraryCatalogService componentLibraryCatalogService;

    @Mock
    private MetadataQueryService metadataQueryService;

    private TopologyQueryService topologyQueryService;

    @BeforeEach
    void setUp() {
        when(moduleManager.find(org.apache.skywalking.oap.server.core.CoreModule.NAME))
            .thenReturn(coreProviderHolder);
        when(coreProviderHolder.provider()).thenReturn(coreServiceHolder);
        when(coreServiceHolder.getService(IComponentLibraryCatalogService.class))
            .thenReturn(componentLibraryCatalogService);
        when(coreServiceHolder.getService(MetadataQueryService.class))
            .thenReturn(metadataQueryService);

        when(moduleManager.find(StorageModule.NAME))
            .thenReturn(storageProviderHolder);
        when(storageProviderHolder.provider()).thenReturn(storageServiceHolder);
        when(storageServiceHolder.getService(ITopologyQueryDAO.class))
            .thenReturn(topologyQueryDAO);

        topologyQueryService = new TopologyQueryService(moduleManager, storageModels);
    }

    @Test
    void getGlobalTopology_shouldReturnEmptyTopology_whenNoRelations() throws Exception {
        when(topologyQueryDAO.loadServiceRelationsDetectedAtServerSideDebuggable(any(Duration.class)))
            .thenReturn(Collections.emptyList());
        when(topologyQueryDAO.loadServiceRelationDetectedAtClientSideDebuggable(any(Duration.class)))
            .thenReturn(Collections.emptyList());

        Duration duration = buildDuration("2026-05-20 0000", "2026-05-20 2359");

        Topology topology = topologyQueryService.getGlobalTopology(duration, null);

        assertThat(topology).isNotNull();
        assertThat(topology.getNodes()).isEmpty();
        assertThat(topology.getCalls()).isEmpty();
    }

    @Test
    void getGlobalTopology_shouldReturnCompleteTopology_whenRelationsExist() throws Exception {
        List<Call.CallDetail> serverSideCalls = new ArrayList<>();
        Call.CallDetail serverCall = new Call.CallDetail();
        serverCall.setSource("service-1");
        serverCall.setTarget("service-2");
        serverCall.setComponentId(1);
        serverSideCalls.add(serverCall);

        List<Call.CallDetail> clientSideCalls = new ArrayList<>();
        Call.CallDetail clientCall = new Call.CallDetail();
        clientCall.setSource("service-1");
        clientCall.setTarget("service-2");
        clientCall.setComponentId(1);
        clientSideCalls.add(clientCall);

        when(topologyQueryDAO.loadServiceRelationsDetectedAtServerSideDebuggable(any(Duration.class)))
            .thenReturn(serverSideCalls);
        when(topologyQueryDAO.loadServiceRelationDetectedAtClientSideDebuggable(any(Duration.class)))
            .thenReturn(clientSideCalls);
        when(componentLibraryCatalogService.getComponentName(1)).thenReturn("HTTP");

        Duration duration = buildDuration("2026-05-20 0000", "2026-05-20 2359");

        Topology topology = topologyQueryService.getGlobalTopology(duration, null);

        assertThat(topology).isNotNull();
        assertThat(topology.getNodes()).isNotEmpty();
        assertThat(topology.getCalls()).isNotEmpty();
    }

    @Test
    void getServiceTopology_shouldReturnEmptyTopology_whenServiceIdsEmpty() throws Exception {
        Duration duration = buildDuration("2026-05-20 0000", "2026-05-20 2359");

        Topology topology = topologyQueryService.getServiceTopology(duration, Collections.emptyList());

        assertThat(topology).isNotNull();
        assertThat(topology.getNodes()).isEmpty();
        assertThat(topology.getCalls()).isEmpty();
    }

    @Test
    void getServiceTopology_shouldReturnCompleteTopology_whenServiceRelationsExist() throws Exception {
        List<String> serviceIds = Arrays.asList("service-1", "service-2");

        List<Call.CallDetail> serverSideCalls = new ArrayList<>();
        Call.CallDetail serverCall = new Call.CallDetail();
        serverCall.setSource("service-1");
        serverCall.setTarget("service-2");
        serverCall.setComponentId(1);
        serverSideCalls.add(serverCall);

        List<Call.CallDetail> clientSideCalls = new ArrayList<>();

        when(topologyQueryDAO.loadServiceRelationDetectedAtClientSideDebuggable(any(Duration.class), anyList()))
            .thenReturn(clientSideCalls);
        when(topologyQueryDAO.loadServiceRelationsDetectedAtServerSideDebuggable(any(Duration.class), anyList()))
            .thenReturn(serverSideCalls);
        when(componentLibraryCatalogService.getComponentName(1)).thenReturn("HTTP");

        Duration duration = buildDuration("2026-05-20 0000", "2026-05-20 2359");

        Topology topology = topologyQueryService.getServiceTopology(duration, serviceIds);

        assertThat(topology).isNotNull();
        assertThat(topology.getNodes()).isNotEmpty();
        assertThat(topology.getCalls()).hasSize(1);
    }

    @Test
    void getServiceTopology_shouldNotLoseEdges_inShortTimeWindow() throws Exception {
        List<String> serviceIds = Arrays.asList("service-1", "service-2", "service-3");

        List<Call.CallDetail> serverSideCalls = new ArrayList<>();
        Call.CallDetail call1 = new Call.CallDetail();
        call1.setSource("service-1");
        call1.setTarget("service-2");
        call1.setComponentId(1);
        serverSideCalls.add(call1);

        Call.CallDetail call2 = new Call.CallDetail();
        call2.setSource("service-2");
        call2.setTarget("service-3");
        call2.setComponentId(1);
        serverSideCalls.add(call2);

        when(topologyQueryDAO.loadServiceRelationDetectedAtClientSideDebuggable(any(Duration.class), anyList()))
            .thenReturn(Collections.emptyList());
        when(topologyQueryDAO.loadServiceRelationsDetectedAtServerSideDebuggable(any(Duration.class), anyList()))
            .thenReturn(serverSideCalls);
        when(componentLibraryCatalogService.getComponentName(1)).thenReturn("HTTP");

        Duration shortDuration = buildDuration("2026-05-20 1200", "2026-05-20 1205");

        Topology topology = topologyQueryService.getServiceTopology(shortDuration, serviceIds);

        assertThat(topology).isNotNull();
        assertThat(topology.getCalls()).hasSize(2);
    }

    @Test
    void getServiceTopology_shouldReturnStableStructure_whenNoData() throws Exception {
        List<String> serviceIds = Arrays.asList("service-1");

        when(topologyQueryDAO.loadServiceRelationDetectedAtClientSideDebuggable(any(Duration.class), anyList()))
            .thenReturn(Collections.emptyList());
        when(topologyQueryDAO.loadServiceRelationsDetectedAtServerSideDebuggable(any(Duration.class), anyList()))
            .thenReturn(Collections.emptyList());

        Duration duration = buildDuration("2026-05-20 0000", "2026-05-20 2359");

        Topology topology = topologyQueryService.getServiceTopology(duration, serviceIds);

        assertThat(topology).isNotNull();
        assertThat(topology.getNodes()).isEmpty();
        assertThat(topology.getCalls()).isEmpty();
        assertThat(topology.getDebuggingTrace()).isNull();
    }

    @Test
    void getServiceInstanceTopology_shouldReturnCompleteInstanceRelations() throws Exception {
        List<Call.CallDetail> serverSideCalls = new ArrayList<>();
        Call.CallDetail serverCall = new Call.CallDetail();
        serverCall.setSource("service-1_instance-1");
        serverCall.setTarget("service-2_instance-1");
        serverCall.setComponentId(1);
        serverSideCalls.add(serverCall);

        List<Call.CallDetail> clientSideCalls = new ArrayList<>();

        when(topologyQueryDAO.loadInstanceRelationDetectedAtClientSideDebuggable(anyString(), anyString(), any(Duration.class)))
            .thenReturn(clientSideCalls);
        when(topologyQueryDAO.loadInstanceRelationDetectedAtServerSideDebuggable(anyString(), anyString(), any(Duration.class)))
            .thenReturn(serverSideCalls);

        Duration duration = buildDuration("2026-05-20 0000", "2026-05-20 2359");

        ServiceInstanceTopology topology = topologyQueryService.getServiceInstanceTopology(
            "service-1", "service-2", duration);

        assertThat(topology).isNotNull();
        assertThat(topology.getInstances()).isNotEmpty();
    }

    @Test
    void getEndpointDependencies_shouldReturnEndpointTopology() throws Exception {
        List<Call.CallDetail> serverSideCalls = new ArrayList<>();
        Call.CallDetail call = new Call.CallDetail();
        call.setSource("endpoint-1");
        call.setTarget("endpoint-2");
        call.setDetectPoints(Arrays.asList(DetectPoint.SERVER));
        serverSideCalls.add(call);

        when(topologyQueryDAO.loadEndpointRelationDebuggable(any(Duration.class), anyString()))
            .thenReturn(serverSideCalls);

        Duration duration = buildDuration("2026-05-20 0000", "2026-05-20 2359");

        EndpointTopology topology = topologyQueryService.getEndpointDependencies(duration, "endpoint-1");

        assertThat(topology).isNotNull();
        assertThat(topology.getNodes()).isNotEmpty();
        assertThat(topology.getCalls()).hasSize(1);
    }

    @Test
    void getGlobalTopology_shouldFilterByLayer() throws Exception {
        List<org.apache.skywalking.oap.server.core.query.type.Service> services = new ArrayList<>();
        org.apache.skywalking.oap.server.core.query.type.Service service = new org.apache.skywalking.oap.server.core.query.type.Service();
        service.setId("service-1");
        service.setName("test-service");
        services.add(service);

        when(metadataQueryService.listServices("GENERAL", null)).thenReturn(services);

        List<Call.CallDetail> serverSideCalls = new ArrayList<>();
        Call.CallDetail call = new Call.CallDetail();
        call.setSource("service-1");
        call.setTarget("service-2");
        call.setComponentId(1);
        serverSideCalls.add(call);

        when(topologyQueryDAO.loadServiceRelationDetectedAtClientSideDebuggable(any(Duration.class), anyList()))
            .thenReturn(Collections.emptyList());
        when(topologyQueryDAO.loadServiceRelationsDetectedAtServerSideDebuggable(any(Duration.class), anyList()))
            .thenReturn(serverSideCalls);
        when(componentLibraryCatalogService.getComponentName(1)).thenReturn("HTTP");

        Duration duration = buildDuration("2026-05-20 0000", "2026-05-20 2359");

        Topology topology = topologyQueryService.getGlobalTopology(duration, "GENERAL");

        assertThat(topology).isNotNull();
        verify(metadataQueryService).listServices("GENERAL", null);
    }

    @Test
    void getServiceTopology_shouldHandleOutOfScopeServices() throws Exception {
        List<String> serviceIds = Arrays.asList("service-2");

        List<Call.CallDetail> clientSideCalls = new ArrayList<>();
        Call.CallDetail clientCall = new Call.CallDetail();
        clientCall.setSource("service-1");
        clientCall.setTarget("service-2");
        clientCall.setComponentId(2);
        clientSideCalls.add(clientCall);

        List<Call.CallDetail> serverSideCalls = new ArrayList<>();

        List<Call.CallDetail> sourceCalls = new ArrayList<>();
        Call.CallDetail sourceCall = new Call.CallDetail();
        sourceCall.setTarget("service-1");
        sourceCall.setComponentId(1);
        sourceCalls.add(sourceCall);

        when(topologyQueryDAO.loadServiceRelationDetectedAtClientSideDebuggable(any(Duration.class), anyList()))
            .thenReturn(clientSideCalls);
        when(topologyQueryDAO.loadServiceRelationsDetectedAtServerSideDebuggable(any(Duration.class), anyList()))
            .thenReturn(serverSideCalls)
            .thenReturn(sourceCalls);
        when(componentLibraryCatalogService.getComponentName(1)).thenReturn("HTTP");
        when(componentLibraryCatalogService.getComponentName(2)).thenReturn("gRPC");

        Duration duration = buildDuration("2026-05-20 0000", "2026-05-20 2359");

        Topology topology = topologyQueryService.getServiceTopology(duration, serviceIds);

        assertThat(topology).isNotNull();
    }

    private Duration buildDuration(String start, String end) {
        Duration duration = new Duration();
        duration.setStart(start);
        duration.setEnd(end);
        duration.setStep(Step.MINUTE);
        return duration;
    }
}
