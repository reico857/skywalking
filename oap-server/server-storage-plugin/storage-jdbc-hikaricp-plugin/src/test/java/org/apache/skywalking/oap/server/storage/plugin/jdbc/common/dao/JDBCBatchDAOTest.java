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

package org.apache.skywalking.oap.server.storage.plugin.jdbc.common.dao;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Collections;
import java.util.stream.IntStream;
import org.apache.skywalking.oap.server.library.client.request.PrepareRequest;
import org.apache.skywalking.oap.server.storage.plugin.jdbc.SQLExecutor;
import org.junit.jupiter.api.Test;

class JDBCBatchDAOTest {

    @Test
    void selectPartitionShouldUseSqlTextInsteadOfRequestClass() {
        final long distinctPartitions = IntStream.range(0, 64)
                                                 .mapToObj(i -> request("insert into table_" + i + " values (?)"))
                                                 .map(request -> JDBCBatchDAO.selectPartition(request, 32))
                                                 .distinct()
                                                 .count();

        assertThat(distinctPartitions).isGreaterThan(1);
    }

    @Test
    void selectPartitionShouldReturnZeroWhenSinglePartition() {
        assertThat(JDBCBatchDAO.selectPartition(request("insert into segment values (?)"), 1)).isZero();
    }

    private PrepareRequest request(final String sql) {
        return new SQLExecutor(sql, Collections.singletonList(1), null);
    }
}
