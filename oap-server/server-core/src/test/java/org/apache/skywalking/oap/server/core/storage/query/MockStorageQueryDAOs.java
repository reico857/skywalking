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

package org.apache.skywalking.oap.server.core.storage.query;

import org.apache.skywalking.oap.server.core.Const;
import org.apache.skywalking.oap.server.core.analysis.manual.relation.instance.ServiceInstanceRelationServerSideMetrics;
import org.apache.skywalking.oap.server.core.analysis.manual.relation.service.ServiceRelationClientSideMetrics;
import org.apache.skywalking.oap.server.core.analysis.manual.relation.service.ServiceRelationServerSideMetrics;
import org.apache.skywalking.oap.server.core.analysis.manual.searchtag.Tag;
import org.apache.skywalking.oap.server.core.analysis.manual.segment.SegmentRecord;
import org.apache.skywalking.oap.server.core.analysis.metrics.DataTable;
import org.apache.skywalking.oap.server.core.query.input.Duration;
import org.apache.skywalking.oap.server.core.query.input.MetricsCondition;
import org.apache.skywalking.oap.server.core.query.type.Call;
import org.apache.skywalking.oap.server.core.query.type.HeatMap;
import org.apache.skywalking.oap.server.core.query.type.IntValues;
import org.apache.skywalking.oap.server.core.query.type.KVInt;
import org.apache.skywalking.oap.server.core.query.type.KeyValue;
import org.apache.skywalking.oap.server.core.query.type.MetricsValues;
import org.apache.skywalking.oap.server.core.query.type.QueryOrder;
import org.apache.skywalking.oap.server.core.query.type.Span;
import org.apache.skywalking.oap.server.core.query.type.TraceBrief;
import org.apache.skywalking.oap.server.core.query.type.TraceState;
import org.apache.skywalking.oap.server.core.query.type.debugging.DebuggingSpan;
import org.apache.skywalking.oap.server.core.query.type.debugging.DebuggingTraceContext;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Mock implementation of storage query DAOs for GraphQL query testing.
 *
 * This mock allows simulating various storage layer behaviors including:
 * - Normal data returns
 * - Empty list returns
 * - Partial field缺失 (simulating incomplete index)
 * - Time range out-of-bounds data
 * - Delayed/out-of-order data
 * - Null returns instead of empty lists
 *
 * Usage:
 * <pre>
 * MockTraceQueryDAO mockDAO = new MockTraceQueryDAO();
 * mockDAO.setTraceData("trace-id-1", buildSegmentRecords());
 * mockDAO.setReturnNullForTraceId("trace-id-2");
 * </pre>
 */
public class MockTraceQueryDAO implements ITraceQueryDAO {

    private final Map<String, List<SegmentRecord>> traceData = new HashMap<>();
    private final Map<String, Boolean> returnNullFlags = new HashMap<>();
    private final List<SegmentRecord> basicTraceResults = new ArrayList<>();
    private boolean simulateEmptyList = false;
    private boolean simulateNullReturn = false;
    private boolean simulatePartialFields = false;
    private long queryDelayMs = 0;

    @Override
    public TraceBrief queryBasicTraces(Duration duration,
                                       long minDuration,
                                       long maxDuration,
                                       String serviceId,
                                       String serviceInstanceId,
                                       String endpointId,
                                       String traceId,
                                       int limit,
                                       int from,
                                       TraceState traceState,
                                       QueryOrder queryOrder,
                                       List<Tag> tags) throws IOException {
        simulateDelay();

        if (simulateNullReturn) {
            return null;
        }

        if (simulateEmptyList) {
            TraceBrief brief = new TraceBrief();
            brief.setTraces(new ArrayList<>());
            brief.setTotal(0);
            return brief;
        }

        TraceBrief brief = new TraceBrief();
        brief.setTraces(new ArrayList<>(basicTraceResults));
        brief.setTotal(basicTraceResults.size());
        return brief;
    }

    @Override
    public List<SegmentRecord> queryByTraceId(String traceId, Duration duration) throws IOException {
        simulateDelay();

        if (returnNullFlags.containsKey(traceId)) {
            return null;
        }

        if (simulateEmptyList) {
            return new ArrayList<>();
        }

        if (simulatePartialFields) {
            List<SegmentRecord> records = traceData.get(traceId);
            if (records != null) {
                List<SegmentRecord> partialRecords = new ArrayList<>();
                for (SegmentRecord record : records) {
                    SegmentRecord partial = new SegmentRecord();
                    partial.setSegmentId(record.getSegmentId());
                    partial.setTraceId(record.getTraceId());
                    partial.setDataBinary(new byte[0]);
                    partialRecords.add(partial);
                }
                return partialRecords;
            }
        }

        return traceData.getOrDefault(traceId, new ArrayList<>());
    }

    @Override
    public List<SegmentRecord> queryBySegmentIdList(List<String> segmentIdList, Duration duration) throws IOException {
        simulateDelay();
        return new ArrayList<>();
    }

    @Override
    public List<SegmentRecord> queryByTraceIdWithInstanceId(List<String> traceIdList, List<String> instanceIdList, Duration duration) throws IOException {
        simulateDelay();
        return new ArrayList<>();
    }

    @Override
    public List<Span> doFlexibleTraceQuery(String traceId) throws IOException {
        simulateDelay();
        return new ArrayList<>();
    }

    public void setTraceData(String traceId, List<SegmentRecord> records) {
        traceData.put(traceId, records);
    }

    public void setReturnNullForTraceId(String traceId) {
        returnNullFlags.put(traceId, true);
    }

    public void setBasicTraceResults(List<SegmentRecord> results) {
        basicTraceResults.clear();
        basicTraceResults.addAll(results);
    }

    public void setSimulateEmptyList(boolean simulate) {
        this.simulateEmptyList = simulate;
    }

    public void setSimulateNullReturn(boolean simulate) {
        this.simulateNullReturn = simulate;
    }

    public void setSimulatePartialFields(boolean simulate) {
        this.simulatePartialFields = simulate;
    }

    public void setQueryDelayMs(long delayMs) {
        this.queryDelayMs = delayMs;
    }

    private void simulateDelay() throws IOException {
        if (queryDelayMs > 0) {
            try {
                Thread.sleep(queryDelayMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Query interrupted", e);
            }
        }
    }
}

/**
 * Mock implementation of IMetricsQueryDAO for testing metrics query edge cases.
 *
 * Supports simulating:
 * - Time bucket boundary conditions
 * - Empty value flags
 * - Missing labels
 * - Out-of-order time series data
 * - Null returns
 */
class MockMetricsQueryDAO implements IMetricsQueryDAO {

    private final Map<String, MetricsValues> metricsData = new HashMap<>();
    private final Map<String, List<MetricsValues>> labeledMetricsData = new HashMap<>();
    private boolean simulateEmptyValues = false;
    private boolean simulateNullReturn = false;
    private boolean simulateMissingBuckets = false;
    private boolean simulateOutOfOrderData = false;

    @Override
    public MetricsValues readMetricsValues(MetricsCondition condition,
                                           String valueColumnName,
                                           Duration duration) throws IOException {
        if (simulateNullReturn) {
            return null;
        }

        if (simulateEmptyValues) {
            MetricsValues values = new MetricsValues();
            values.setValues(new IntValues());
            return values;
        }

        String key = buildMetricsKey(condition, duration);
        MetricsValues values = metricsData.get(key);

        if (values == null) {
            values = new MetricsValues();
            values.setValues(new IntValues());
        }

        if (simulateMissingBuckets) {
            IntValues originalValues = values.getValues();
            IntValues sparseValues = new IntValues();
            for (int i = 0; i < originalValues.getValues().size(); i++) {
                if (i % 2 == 0) {
                    sparseValues.addKVInt(originalValues.getValues().get(i));
                }
            }
            values.setValues(sparseValues);
        }

        if (simulateOutOfOrderData) {
            IntValues originalValues = values.getValues();
            IntValues reorderedValues = new IntValues();
            for (int i = originalValues.getValues().size() - 1; i >= 0; i--) {
                reorderedValues.addKVInt(originalValues.getValues().get(i));
            }
            values.setValues(reorderedValues);
        }

        return values;
    }

    @Override
    public List<MetricsValues> readLabeledMetricsValues(MetricsCondition condition,
                                                        String valueColumnName,
                                                        List<KeyValue> labels,
                                                        Duration duration) throws IOException {
        if (simulateNullReturn) {
            return null;
        }

        if (simulateEmptyValues) {
            return new ArrayList<>();
        }

        String key = buildMetricsKey(condition, duration);
        List<MetricsValues> values = labeledMetricsData.get(key);

        if (values == null) {
            return new ArrayList<>();
        }

        return values;
    }

    @Override
    public List<MetricsValues> readLabeledMetricsValuesWithoutEntity(String metricName,
                                                                     String valueColumnName,
                                                                     List<KeyValue> labels,
                                                                     Duration duration) throws IOException {
        return new ArrayList<>();
    }

    @Override
    public List<String> listEntityIdsInRange(String metricName,
                                             String valueColumnName,
                                             Duration duration,
                                             int limit) throws IOException {
        return new ArrayList<>();
    }

    @Override
    public HeatMap readHeatMap(MetricsCondition condition,
                               String valueColumnName,
                               Duration duration) throws IOException {
        if (simulateNullReturn) {
            return null;
        }

        HeatMap heatMap = new HeatMap();
        if (simulateEmptyValues) {
            return heatMap;
        }

        String key = buildMetricsKey(condition, duration);
        MetricsValues values = metricsData.get(key);
        if (values != null) {
            for (KVInt kvInt : values.getValues().getValues()) {
                DataTable data = new DataTable();
                data.put("0", String.valueOf(kvInt.getValue()));
                heatMap.buildColumn(kvInt.getId(), data.toStorageData(), 0);
            }
        }

        return heatMap;
    }

    public void setMetricsData(String key, MetricsValues values) {
        metricsData.put(key, values);
    }

    public void setLabeledMetricsData(String key, List<MetricsValues> values) {
        labeledMetricsData.put(key, values);
    }

    public void setSimulateEmptyValues(boolean simulate) {
        this.simulateEmptyValues = simulate;
    }

    public void setSimulateNullReturn(boolean simulate) {
        this.simulateNullReturn = simulate;
    }

    public void setSimulateMissingBuckets(boolean simulate) {
        this.simulateMissingBuckets = simulate;
    }

    public void setSimulateOutOfOrderData(boolean simulate) {
        this.simulateOutOfOrderData = simulate;
    }

    private String buildMetricsKey(MetricsCondition condition, Duration duration) {
        return condition.getName() + "_" + duration.getStart() + "_" + duration.getEnd();
    }
}

/**
 * Mock implementation of ITopologyQueryDAO for testing topology query edge cases.
 *
 * Supports simulating:
 * - Complete service relations
 * - Empty relations
 * - Partial relations (missing edges)
 * - Null returns
 * - Short time window data loss
 */
class MockTopologyQueryDAO implements ITopologyQueryDAO {

    private List<Call.CallDetail> serverSideCalls = new ArrayList<>();
    private List<Call.CallDetail> clientSideCalls = new ArrayList<>();
    private List<Call.CallDetail> instanceServerSideCalls = new ArrayList<>();
    private List<Call.CallDetail> instanceClientSideCalls = new ArrayList<>();
    private List<Call.CallDetail> endpointCalls = new ArrayList<>();

    private boolean simulateEmptyRelations = false;
    private boolean simulateNullReturn = false;
    private boolean simulatePartialRelations = false;
    private boolean simulateShortTimeWindowLoss = false;

    @Override
    public List<Call.CallDetail> loadServiceRelationsDetectedAtServerSide(Duration duration) throws IOException {
        if (simulateNullReturn) {
            return null;
        }

        if (simulateEmptyRelations) {
            return new ArrayList<>();
        }

        if (simulateShortTimeWindowLoss) {
            List<Call.CallDetail> filtered = new ArrayList<>();
            for (Call.CallDetail call : serverSideCalls) {
                if (Math.random() > 0.5) {
                    filtered.add(call);
                }
            }
            return filtered;
        }

        if (simulatePartialRelations) {
            List<Call.CallDetail> partial = new ArrayList<>();
            for (int i = 0; i < serverSideCalls.size() / 2; i++) {
                partial.add(serverSideCalls.get(i));
            }
            return partial;
        }

        return serverSideCalls;
    }

    @Override
    public List<Call.CallDetail> loadServiceRelationDetectedAtClientSide(Duration duration) throws IOException {
        if (simulateNullReturn) {
            return null;
        }

        if (simulateEmptyRelations) {
            return new ArrayList<>();
        }

        return clientSideCalls;
    }

    @Override
    public List<Call.CallDetail> loadServiceRelationsDetectedAtServerSide(Duration duration,
                                                                          List<String> serviceIds) throws IOException {
        if (simulateNullReturn) {
            return null;
        }

        if (simulateEmptyRelations) {
            return new ArrayList<>();
        }

        List<Call.CallDetail> filtered = new ArrayList<>();
        for (Call.CallDetail call : serverSideCalls) {
            if (serviceIds.contains(call.getSource()) || serviceIds.contains(call.getTarget())) {
                filtered.add(call);
            }
        }
        return filtered;
    }

    @Override
    public List<Call.CallDetail> loadServiceRelationDetectedAtClientSide(Duration duration,
                                                                         List<String> serviceIds) throws IOException {
        if (simulateNullReturn) {
            return null;
        }

        if (simulateEmptyRelations) {
            return new ArrayList<>();
        }

        List<Call.CallDetail> filtered = new ArrayList<>();
        for (Call.CallDetail call : clientSideCalls) {
            if (serviceIds.contains(call.getSource()) || serviceIds.contains(call.getTarget())) {
                filtered.add(call);
            }
        }
        return filtered;
    }

    @Override
    public List<Call.CallDetail> loadInstanceRelationDetectedAtServerSide(String clientServiceId,
                                                                          String serverServiceId,
                                                                          Duration duration) throws IOException {
        if (simulateNullReturn) {
            return null;
        }

        if (simulateEmptyRelations) {
            return new ArrayList<>();
        }

        return instanceServerSideCalls;
    }

    @Override
    public List<Call.CallDetail> loadInstanceRelationDetectedAtClientSide(String clientServiceId,
                                                                          String serverServiceId,
                                                                          Duration duration) throws IOException {
        if (simulateNullReturn) {
            return null;
        }

        if (simulateEmptyRelations) {
            return new ArrayList<>();
        }

        return instanceClientSideCalls;
    }

    @Override
    public List<Call.CallDetail> loadEndpointRelation(Duration duration,
                                                      String destEndpointId) throws IOException {
        if (simulateNullReturn) {
            return null;
        }

        if (simulateEmptyRelations) {
            return new ArrayList<>();
        }

        return endpointCalls;
    }

    @Override
    public List<Call.CallDetail> loadProcessRelationDetectedAtClientSide(String serviceInstanceId,
                                                                         Duration duration) throws IOException {
        return new ArrayList<>();
    }

    @Override
    public List<Call.CallDetail> loadProcessRelationDetectedAtServerSide(String serviceInstanceId,
                                                                         Duration duration) throws IOException {
        return new ArrayList<>();
    }

    public void setServerSideCalls(List<Call.CallDetail> calls) {
        this.serverSideCalls = calls;
    }

    public void setClientSideCalls(List<Call.CallDetail> calls) {
        this.clientSideCalls = calls;
    }

    public void setInstanceServerSideCalls(List<Call.CallDetail> calls) {
        this.instanceServerSideCalls = calls;
    }

    public void setInstanceClientSideCalls(List<Call.CallDetail> calls) {
        this.instanceClientSideCalls = calls;
    }

    public void setEndpointCalls(List<Call.CallDetail> calls) {
        this.endpointCalls = calls;
    }

    public void setSimulateEmptyRelations(boolean simulate) {
        this.simulateEmptyRelations = simulate;
    }

    public void setSimulateNullReturn(boolean simulate) {
        this.simulateNullReturn = simulate;
    }

    public void setSimulatePartialRelations(boolean simulate) {
        this.simulatePartialRelations = simulate;
    }

    public void setSimulateShortTimeWindowLoss(boolean simulate) {
        this.simulateShortTimeWindowLoss = simulate;
    }
}
