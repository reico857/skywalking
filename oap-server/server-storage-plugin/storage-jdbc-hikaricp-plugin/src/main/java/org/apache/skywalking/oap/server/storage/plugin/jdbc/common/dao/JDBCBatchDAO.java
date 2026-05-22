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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.apache.skywalking.oap.server.core.storage.IBatchDAO;
import org.apache.skywalking.oap.server.library.batchqueue.BatchQueue;
import org.apache.skywalking.oap.server.library.batchqueue.BatchQueueConfig;
import org.apache.skywalking.oap.server.library.batchqueue.BatchQueueManager;
import org.apache.skywalking.oap.server.library.batchqueue.BatchQueueStats;
import org.apache.skywalking.oap.server.library.batchqueue.BufferStrategy;
import org.apache.skywalking.oap.server.library.batchqueue.PartitionPolicy;
import org.apache.skywalking.oap.server.library.batchqueue.ThreadPolicy;
import org.apache.skywalking.oap.server.library.client.jdbc.hikaricp.JDBCClient;
import org.apache.skywalking.oap.server.library.client.request.InsertRequest;
import org.apache.skywalking.oap.server.library.client.request.PrepareRequest;
import org.apache.skywalking.oap.server.library.module.ModuleManager;
import org.apache.skywalking.oap.server.library.util.CollectionUtils;
import org.apache.skywalking.oap.server.storage.plugin.jdbc.BatchSQLExecutor;
import org.apache.skywalking.oap.server.storage.plugin.jdbc.SQLExecutor;
import org.apache.skywalking.oap.server.telemetry.TelemetryModule;
import org.apache.skywalking.oap.server.telemetry.api.CounterMetrics;
import org.apache.skywalking.oap.server.telemetry.api.GaugeMetrics;
import org.apache.skywalking.oap.server.telemetry.api.MetricsCreator;
import org.apache.skywalking.oap.server.telemetry.api.MetricsTag;

@Slf4j
public class JDBCBatchDAO implements IBatchDAO {
    private static final int TOP_N = 3;

    private final JDBCClient jdbcClient;
    private final BatchQueue<PrepareRequest> queue;
    private final int maxBatchSqlSize;
    private final CounterMetrics batchFailureCounter;
    private final CounterMetrics batchFallbackCounter;
    private final CounterMetrics batchFallbackFailureCounter;
    private final CounterMetrics queueRejectCounter;
    private final Map<String, GaugeMetrics> queueUsageGauge;

    public JDBCBatchDAO(final ModuleManager moduleManager,
                        final JDBCClient jdbcClient,
                        final int maxBatchSqlSize,
                        final int asyncBatchPersistentPoolSize) {
        this.jdbcClient = jdbcClient;
        if (log.isDebugEnabled()) {
            log.debug("JDBC_ASYNC_BATCH_PERSISTENT poolSize: {}, maxBatchSqlSize:{}", asyncBatchPersistentPoolSize, maxBatchSqlSize);
        }
        this.maxBatchSqlSize = maxBatchSqlSize;

        final MetricsCreator metricsCreator = moduleManager.find(TelemetryModule.NAME)
                                                           .provider()
                                                           .getService(MetricsCreator.class);
        this.batchFailureCounter = metricsCreator.createCounter(
            "storage_async_batch_failure_count",
            "The number of async JDBC batch executions that failed before fallback.",
            new MetricsTag.Keys("storage", "mode"),
            new MetricsTag.Values("jdbc", "batch")
        );
        this.batchFallbackCounter = metricsCreator.createCounter(
            "storage_async_batch_fallback_count",
            "The number of JDBC requests executed through single-row fallback after async batch failure.",
            new MetricsTag.Keys("storage"),
            new MetricsTag.Values("jdbc")
        );
        this.batchFallbackFailureCounter = metricsCreator.createCounter(
            "storage_async_batch_fallback_failure_count",
            "The number of JDBC requests that still failed after single-row fallback.",
            new MetricsTag.Keys("storage"),
            new MetricsTag.Values("jdbc")
        );
        this.queueRejectCounter = metricsCreator.createCounter(
            "storage_async_batch_queue_reject_count",
            "The number of JDBC async batch requests rejected by the queue.",
            new MetricsTag.Keys("storage"),
            new MetricsTag.Values("jdbc")
        );
        final Map<String, GaugeMetrics> gauges = new LinkedHashMap<>();
        gauges.put("total", metricsCreator.createGauge(
            "storage_async_batch_queue_used_percentage",
            "The percentage of queue used in JDBC async batch persistence.",
            new MetricsTag.Keys("storage", "slot"),
            new MetricsTag.Values("jdbc", "total")
        ));
        for (int i = 1; i <= TOP_N; i++) {
            gauges.put("top" + i, metricsCreator.createGauge(
                "storage_async_batch_queue_used_percentage",
                "The percentage of queue used in JDBC async batch persistence.",
                new MetricsTag.Keys("storage", "slot"),
                new MetricsTag.Values("jdbc", "top" + i)
            ));
        }
        this.queueUsageGauge = gauges;

        this.queue = BatchQueueManager.create(
            "JDBC_ASYNC_BATCH_PERSISTENT",
            BatchQueueConfig.<PrepareRequest>builder()
                .threads(ThreadPolicy.fixed(asyncBatchPersistentPoolSize))
                .partitions(PartitionPolicy.fixed(asyncBatchPersistentPoolSize))
                .partitionSelector(JDBCBatchDAO::selectPartition)
                .bufferSize(10_000)
                .strategy(BufferStrategy.BLOCKING)
                .consumer(this::flush)
                .maxIdleMs(20)
                .build()
        );
    }

    static int selectPartition(final PrepareRequest prepareRequest, final int partitionCount) {
        if (partitionCount <= 1) {
            return 0;
        }
        return (prepareRequest.toString().hashCode() & Integer.MAX_VALUE) % partitionCount;
    }

    @Override
    public CompletableFuture<Void> flush(final List<PrepareRequest> prepareRequests) {
        if (CollectionUtils.isEmpty(prepareRequests)) {
            updateQueueUsageGauges();
            return CompletableFuture.completedFuture(null);
        }

        final List<PrepareRequest> sqls = new ArrayList<>();
        prepareRequests.forEach(prepareRequest -> {
            sqls.add(prepareRequest);
            final SQLExecutor sqlExecutor = (SQLExecutor) prepareRequest;
            if (!CollectionUtils.isEmpty(sqlExecutor.getAdditionalSQLs())) {
                sqls.addAll(sqlExecutor.getAdditionalSQLs());
            }
        });

        if (log.isDebugEnabled()) {
            log.debug("to execute sql statements execute, data size: {}, maxBatchSqlSize: {}", sqls.size(), maxBatchSqlSize);
        }

        final var batchRequestsOfSql = sqls.stream().collect(Collectors.groupingBy(Function.identity()));
        batchRequestsOfSql.forEach((sql, requests) -> {
            try {
                final var batchSQLExecutor = new BatchSQLExecutor(jdbcClient, requests);
                batchSQLExecutor.invoke(maxBatchSqlSize);
            } catch (Exception e) {
                batchFailureCounter.inc();
                log.error("Batch SQL execution failed, fallback to single request mode. sql: {}, requestCount: {}", sql, requests.size(), e);
                flushOneByOne(requests, sql);
            }
        });
        if (log.isDebugEnabled()) {
            log.debug("execute sql statements done, data size: {}, maxBatchSqlSize: {}", prepareRequests.size(), maxBatchSqlSize);
        }
        updateQueueUsageGauges();
        return CompletableFuture.completedFuture(null);
    }

    private void flushOneByOne(final List<PrepareRequest> requests, final PrepareRequest sql) {
        batchFallbackCounter.inc(requests.size());
        for (final PrepareRequest request : requests) {
            try {
                new BatchSQLExecutor(jdbcClient, List.of(request)).invoke(1);
            } catch (Exception ex) {
                batchFallbackFailureCounter.inc();
                log.error("Single SQL execution failed after batch fallback. sql: {}", sql, ex);
            }
        }
    }

    @Override
    public void insert(final InsertRequest insertRequest) {
        if (!this.queue.produce(insertRequest)) {
            queueRejectCounter.inc();
            updateQueueUsageGauges();
            log.error("JDBC_ASYNC_BATCH_PERSISTENT queue rejected request: {}", insertRequest);
        }
    }

    private void updateQueueUsageGauges() {
        final BatchQueueStats stats = queue.stats();
        queueUsageGauge.get("total").setValue(stats.totalUsedPercentage());
        final List<BatchQueueStats.PartitionUsage> topPartitions = stats.topN(TOP_N);
        for (int i = 1; i <= TOP_N; i++) {
            if (i <= topPartitions.size()) {
                queueUsageGauge.get("top" + i).setValue(topPartitions.get(i - 1).getUsedPercentage());
            } else {
                queueUsageGauge.get("top" + i).setValue(0);
            }
        }
    }
}
