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

import java.util.List;
import org.apache.skywalking.oap.server.core.CoreModule;
import org.apache.skywalking.oap.server.core.query.TopologyQueryService;
import org.apache.skywalking.oap.server.core.query.enumeration.Step;
import org.apache.skywalking.oap.server.core.query.input.Duration;
import org.apache.skywalking.oap.server.core.query.type.Topology;
import org.apache.skywalking.oap.server.library.module.ModuleManager;
import org.apache.skywalking.oap.server.library.module.ModuleProviderHolder;
import org.apache.skywalking.oap.server.library.module.ModuleServiceHolder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TopologyQueryTest {
    @Mock
    private ModuleManager moduleManager;

    @Mock
    private ModuleProviderHolder providerHolder;

    @Mock
    private ModuleServiceHolder serviceHolder;

    @Mock
    private TopologyQueryService topologyQueryService;

    private TopologyQuery query;

    @BeforeEach
    void setUp() {
        when(moduleManager.find(CoreModule.NAME)).thenReturn(providerHolder);
        when(providerHolder.provider()).thenReturn(serviceHolder);
        when(serviceHolder.getService(TopologyQueryService.class)).thenReturn(topologyQueryService);
        query = new TopologyQuery(moduleManager);
    }

    @Test
    void getServicesTopology_returnsEmptyTopologyWhenServiceReturnsNull() throws Exception {
        Duration duration = duration();
        when(topologyQueryService.getServiceTopology(duration, List.of("service-a"))).thenReturn(null);

        Topology result = query.getServicesTopology(List.of("service-a"), duration, false).join();

        assertNotNull(result);
        assertTrue(result.getNodes().isEmpty());
        assertTrue(result.getCalls().isEmpty());
    }

    @Test
    void getServiceTopology_wrapsSingleServiceSelection() throws Exception {
        Duration duration = duration();
        when(topologyQueryService.getServiceTopology(duration, List.of("service-a"))).thenReturn(new Topology());

        Topology result = query.getServiceTopology("service-a", duration, false);

        assertNotNull(result);
        verify(topologyQueryService).getServiceTopology(duration, List.of("service-a"));
    }

    private Duration duration() {
        Duration duration = new Duration();
        duration.setStart("2025-01-01 00:00");
        duration.setEnd("2025-01-01 00:01");
        duration.setStep(Step.MINUTE);
        return duration;
    }
}
