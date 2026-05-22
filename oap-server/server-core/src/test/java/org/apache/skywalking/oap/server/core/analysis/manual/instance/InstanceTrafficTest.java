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

package org.apache.skywalking.oap.server.core.analysis.manual.instance;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class InstanceTrafficTest {

    @Test
    void shouldRefreshHeartbeatWithoutChangingInstanceIdentity() {
        final InstanceTraffic registered = newInstanceTraffic("service-id", "instance-a", 202605221010L, 202605221010L,
            properties("java", null));
        final InstanceTraffic heartbeat = newInstanceTraffic("service-id", "instance-a", 202605221011L, 202605221011L,
            properties(null, "10.0.0.8"));

        Assertions.assertEquals(registered.id(), heartbeat.id());

        registered.combine(heartbeat);

        Assertions.assertEquals(202605221011L, registered.getLastPingTimestamp());
        Assertions.assertEquals(202605221010L, registered.getTimeBucket());
        Assertions.assertEquals("java", registered.getProperties().get(InstanceTraffic.PropertyUtil.LANGUAGE).getAsString());
        Assertions.assertEquals("10.0.0.8", registered.getProperties().get(InstanceTraffic.PropertyUtil.IPV4).getAsString());
    }

    private InstanceTraffic newInstanceTraffic(final String serviceId,
                                               final String name,
                                               final long timeBucket,
                                               final long lastPingTimestamp,
                                               final JsonObject properties) {
        final InstanceTraffic traffic = new InstanceTraffic();
        traffic.setServiceId(serviceId);
        traffic.setName(name);
        traffic.setTimeBucket(timeBucket);
        traffic.setLastPingTimestamp(lastPingTimestamp);
        traffic.setProperties(properties);
        return traffic;
    }

    private JsonObject properties(final String language, final String ipv4) {
        final JsonObject properties = new JsonObject();
        if (language != null) {
            properties.addProperty(InstanceTraffic.PropertyUtil.LANGUAGE, language);
        }
        if (ipv4 != null) {
            properties.addProperty(InstanceTraffic.PropertyUtil.IPV4, ipv4);
        }
        return properties;
    }
}
