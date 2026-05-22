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

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import org.apache.skywalking.oap.server.core.CoreModule;
import org.apache.skywalking.oap.server.core.query.TraceQueryService;
import org.apache.skywalking.oap.server.core.query.MetricsQueryService;
import org.apache.skywalking.oap.server.core.query.TopologyQueryService;
import org.apache.skywalking.oap.server.library.module.ModuleManager;
import org.apache.skywalking.oap.server.library.module.ModuleProviderHolder;
import org.apache.skywalking.oap.server.library.module.ModuleServiceHolder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class GraphQLQueryTestBase {
    protected static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
                                                                          .withZone(ZoneId.systemDefault());

    @Mock
    protected ModuleManager moduleManager;

    @Mock
    protected TraceQueryService traceQueryService;

    @Mock
    protected MetricsQueryService metricsQueryService;

    @Mock
    protected TopologyQueryService topologyQueryService;

    @BeforeEach
    public void baseSetup() {
        // Setup core module
        final ModuleProviderHolder coreHolder = mock(ModuleProviderHolder.class);
        when(moduleManager.find(CoreModule.NAME)).thenReturn(coreHolder);
        final ModuleServiceHolder serviceHolder = mock(ModuleServiceHolder.class);
        when(coreHolder.provider()).thenReturn(serviceHolder);

        when(serviceHolder.getService(TraceQueryService.class)).thenReturn(traceQueryService);
        when(serviceHolder.getService(MetricsQueryService.class)).thenReturn(metricsQueryService);
        when(serviceHolder.getService(TopologyQueryService.class)).thenReturn(topologyQueryService);
    }

    protected static long parseTime(String timeStr) {
        return Instant.from(FORMATTER.parse(timeStr, Instant::from)).toEpochMilli();
    }
}
