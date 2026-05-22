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

package org.apache.skywalking.oap.server.core.analysis.worker;

import java.io.IOException;
import java.util.Optional;
import org.apache.skywalking.oap.server.core.analysis.record.Record;
import org.apache.skywalking.oap.server.core.storage.IBatchDAO;
import org.apache.skywalking.oap.server.core.storage.IRecordDAO;
import org.apache.skywalking.oap.server.core.storage.StorageModule;
import org.apache.skywalking.oap.server.core.storage.model.Model;
import org.apache.skywalking.oap.server.core.worker.AbstractWorker;
import org.apache.skywalking.oap.server.library.client.request.InsertRequest;
import org.apache.skywalking.oap.server.library.module.ModuleDefineHolder;
import org.apache.skywalking.oap.server.telemetry.TelemetryModule;
import org.apache.skywalking.oap.server.telemetry.api.CounterMetrics;
import org.apache.skywalking.oap.server.telemetry.api.MetricsCreator;
import org.apache.skywalking.oap.server.telemetry.api.MetricsTag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class RecordPersistentWorker extends AbstractWorker<Record> {

    private static final Logger LOGGER = LoggerFactory.getLogger(RecordPersistentWorker.class);

    private final Model model;
    private final IRecordDAO recordDAO;
    private final IBatchDAO batchDAO;
    private final Optional<AbstractWorker<Record>> nextExportWorker;
    private final CounterMetrics prepareErrorCounter;
    private final CounterMetrics enqueueErrorCounter;

    RecordPersistentWorker(ModuleDefineHolder moduleDefineHolder, Model model, IRecordDAO recordDAO, AbstractWorker<Record> nextExportWorker) {
        super(moduleDefineHolder);
        this.model = model;
        this.recordDAO = recordDAO;
        this.batchDAO = moduleDefineHolder.find(StorageModule.NAME).provider().getService(IBatchDAO.class);
        this.nextExportWorker = Optional.ofNullable(nextExportWorker);

        final MetricsCreator metricsCreator = moduleDefineHolder.find(TelemetryModule.NAME)
                                                                .provider()
                                                                .getService(MetricsCreator.class);
        this.prepareErrorCounter = metricsCreator.createCounter(
            "record_persistent_error_count",
            "The number of record persistence errors before enqueue.",
            new MetricsTag.Keys("model", "stage"),
            new MetricsTag.Values(model.getName(), "prepare")
        );
        this.enqueueErrorCounter = metricsCreator.createCounter(
            "record_persistent_error_count",
            "The number of record persistence errors while enqueueing async batch requests.",
            new MetricsTag.Keys("model", "stage"),
            new MetricsTag.Values(model.getName(), "enqueue")
        );
    }

    @Override
    public void in(Record record) {
        final InsertRequest insertRequest;
        try {
            insertRequest = recordDAO.prepareBatchInsert(model, record);
        } catch (IOException e) {
            prepareErrorCounter.inc();
            LOGGER.error(e.getMessage(), e);
            this.nextExportWorker.ifPresent(exportWorker -> exportWorker.in(record));
            return;
        }

        try {
            batchDAO.insert(insertRequest);
        } catch (RuntimeException e) {
            enqueueErrorCounter.inc();
            LOGGER.error(e.getMessage(), e);
        }
        this.nextExportWorker.ifPresent(exportWorker -> exportWorker.in(record));
    }
}
