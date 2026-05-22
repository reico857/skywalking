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

package org.apache.skywalking.oap.server.core.query;

import java.util.List;
import org.apache.skywalking.oap.server.core.CoreModuleConfig;
import org.apache.skywalking.oap.server.core.analysis.IDManager;
import org.apache.skywalking.oap.server.core.query.input.Duration;
import org.apache.skywalking.oap.server.core.query.type.Service;
import org.apache.skywalking.oap.server.core.query.type.ServiceInstance;
import org.apache.skywalking.oap.server.core.storage.StorageModule;
import org.apache.skywalking.oap.server.core.storage.query.IMetadataQueryDAO;
import org.apache.skywalking.oap.server.library.module.ModuleManager;
import org.apache.skywalking.oap.server.library.module.ModuleProviderHolder;
import org.apache.skywalking.oap.server.library.module.ModuleServiceHolder;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MetadataQueryServiceTest {

    @Mock
    private ModuleManager moduleManager;
    @Mock
    private ModuleProviderHolder providerHolder;
    @Mock
    private ModuleServiceHolder serviceHolder;
    @Mock
    private IMetadataQueryDAO metadataQueryDAO;
    @Mock
    private CoreModuleConfig moduleConfig;

    private MetadataQueryService queryService;

    @BeforeEach
    void setUp() throws Exception {
        when(moduleManager.find(StorageModule.NAME)).thenReturn(providerHolder);
        when(providerHolder.provider()).thenReturn(serviceHolder);
        when(serviceHolder.getService(IMetadataQueryDAO.class)).thenReturn(metadataQueryDAO);
        when(moduleConfig.getServiceCacheRefreshInterval()).thenReturn(1);
        queryService = new MetadataQueryService(moduleManager, moduleConfig);
    }

    @Test
    void shouldDeduplicateInstancesReturnedByRegistryQuery() throws Exception {
        final Duration duration = mock(Duration.class);
        when(duration.getStartTimestamp()).thenReturn(1L);
        when(duration.getEndTimestamp()).thenReturn(2L);
        when(metadataQueryDAO.listInstances(duration, "service-id"))
            .thenReturn(List.of(instance("service-id", "instance-a"), instance("service-id", "instance-a")));

        final List<ServiceInstance> instances = queryService.listInstances(duration, "service-id");

        Assertions.assertEquals(1, instances.size());
        Assertions.assertEquals("instance-a", instances.get(0).getName());
    }

    @Test
    void shouldReturnEmptyWhenRegistryWindowIsInvalid() throws Exception {
        final Duration duration = mock(Duration.class);
        when(duration.getStartTimestamp()).thenReturn(2L);
        when(duration.getEndTimestamp()).thenReturn(2L);

        final List<ServiceInstance> instances = queryService.listInstances(duration, "service-id");

        Assertions.assertTrue(instances.isEmpty());
        verifyNoInteractions(metadataQueryDAO);
    }

    @Test
    void shouldMergeServiceLayersForSameServiceId() throws Exception {
        final String serviceId = IDManager.ServiceID.buildId("checkout-service", true);
        when(metadataQueryDAO.listServices()).thenReturn(List.of(
            service(serviceId, "checkout-service", "GENERAL"),
            service(serviceId, "checkout-service", "MESH")
        ));

        final Service service = queryService.getService(serviceId);

        Assertions.assertNotNull(service);
        Assertions.assertEquals(1, queryService.listServices(null, null).size());
        Assertions.assertEquals(2, service.getLayers().size());
        Assertions.assertTrue(service.getLayers().contains("GENERAL"));
        Assertions.assertTrue(service.getLayers().contains("MESH"));
    }

    private ServiceInstance instance(final String serviceId, final String name) {
        final ServiceInstance instance = new ServiceInstance();
        instance.setId(IDManager.ServiceInstanceID.buildId(serviceId, name));
        instance.setName(name);
        return instance;
    }

    private Service service(final String id, final String name, final String layer) {
        final Service service = new Service();
        service.setId(id);
        service.setName(name);
        service.getLayers().add(layer);
        return service;
    }
}
