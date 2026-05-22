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

import graphql.kickstart.tools.GraphQLQueryResolver;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

import org.apache.skywalking.oap.server.core.Const;
import org.apache.skywalking.oap.server.core.CoreModule;
import org.apache.skywalking.oap.server.core.analysis.metrics.DataLabel;
import org.apache.skywalking.oap.server.core.analysis.metrics.DataTable;
import org.apache.skywalking.oap.server.core.query.AggregationQueryService;
import org.apache.skywalking.oap.server.core.query.MetricDefinition;
import org.apache.skywalking.oap.server.core.query.MetricsMetadataQueryService;
import org.apache.skywalking.oap.server.core.query.MetricsQueryService;
import org.apache.skywalking.oap.server.core.query.PointOfTime;
import org.apache.skywalking.oap.server.core.query.RecordQueryService;
import org.apache.skywalking.oap.server.core.query.enumeration.MetricsType;
import org.apache.skywalking.oap.server.core.query.input.Duration;
import org.apache.skywalking.oap.server.core.query.input.MetricsCondition;
import org.apache.skywalking.oap.server.core.query.input.RecordCondition;
import org.apache.skywalking.oap.server.core.query.input.TopNCondition;
import org.apache.skywalking.oap.server.core.query.type.HeatMap;
import org.apache.skywalking.oap.server.core.query.type.IntValues;
import org.apache.skywalking.oap.server.core.query.type.KVInt;
import org.apache.skywalking.oap.server.core.query.type.KeyValue;
import org.apache.skywalking.oap.server.core.query.type.MetricsValues;
import org.apache.skywalking.oap.server.core.query.type.NullableValue;
import org.apache.skywalking.oap.server.core.query.type.Record;
import org.apache.skywalking.oap.server.core.query.type.SelectedRecord;
import org.apache.skywalking.oap.server.library.module.ModuleManager;

import static org.apache.skywalking.oap.query.graphql.AsyncQueryUtils.queryAsync;

/**
 * Metrics v2 query protocol implementation.
 *
 * @since 8.0.0
 */
public class MetricsQuery implements GraphQLQueryResolver {
    private static final int EMPTY_METRIC_VALUE = 0;

    private final ModuleManager moduleManager;
    private MetricsQueryService metricsQueryService;
    private AggregationQueryService queryService;
    private RecordQueryService recordQueryService;
    private MetricsMetadataQueryService metricsMetadataQueryService;

    public MetricsQuery(ModuleManager moduleManager) {
        this.moduleManager = moduleManager;
    }

    private MetricsMetadataQueryService getMetricsMetadataQueryService() {
        if (metricsMetadataQueryService == null) {
            this.metricsMetadataQueryService = moduleManager.find(CoreModule.NAME)
                                                            .provider()
                                                            .getService(MetricsMetadataQueryService.class);
        }
        return metricsMetadataQueryService;
    }

    private AggregationQueryService getQueryService() {
        if (queryService == null) {
            this.queryService = moduleManager.find(CoreModule.NAME)
                                             .provider()
                                             .getService(AggregationQueryService.class);
        }
        return queryService;
    }

    private RecordQueryService getRecordQueryService() {
        if (recordQueryService == null) {
            this.recordQueryService = moduleManager.find(CoreModule.NAME)
                                                   .provider()
                                                   .getService(RecordQueryService.class);
        }
        return recordQueryService;
    }

    private MetricsQueryService getMetricsQueryService() {
        if (metricsQueryService == null) {
            this.metricsQueryService = moduleManager.find(CoreModule.NAME)
                                                    .provider()
                                                    .getService(MetricsQueryService.class);
        }
        return metricsQueryService;
    }

    /**
     * Metrics definition metadata query. Response the metrics type which determines the suitable query methods.
     */
    public CompletableFuture<MetricsType> typeOfMetrics(String name) {
        return queryAsync(() -> MetricsMetadataQueryService.typeOfMetrics(name));
    }

    /**
     * Get the list of all available metrics in the current OAP server.
     *
     * @param regex to filter the metrics by name, if existing.
     * @return all available metrics.
     */
    public CompletableFuture<List<MetricDefinition>> listMetrics(String regex) {
        return queryAsync(() -> getMetricsMetadataQueryService().listMetrics(regex));
    }

    /**
     * Read metrics single value in the duration of required metrics
     */
    public CompletableFuture<Long> readMetricsValue(MetricsCondition condition, Duration duration) {
        return queryAsync(() -> {
            if (!condition.senseScope() || !condition.getEntity().isValid()) {
                return 0L;
            }
            final NullableValue metricsValue = getMetricsQueryService().readMetricsValue(condition, duration);
            return metricsValue == null ? 0L : metricsValue.getValue();
        });
    }

    public CompletableFuture<NullableValue> readNullableMetricsValue(MetricsCondition condition, Duration duration) {
        return queryAsync(() -> {
            if (!condition.senseScope() || !condition.getEntity().isValid()) {
                return new NullableValue(0, true);
            }
            final NullableValue value = getMetricsQueryService().readMetricsValue(condition, duration);
            return value == null ? new NullableValue(0, true) : value;
        });
    }

    /**
     * Read time-series values in the duration of required metrics
     */
    public CompletableFuture<MetricsValues> readMetricsValues(MetricsCondition condition, Duration duration) {
        return queryAsync(() -> {
            boolean hasScope = condition.senseScope();
            if (!hasScope || !condition.getEntity().isValid()) {
                return emptyMetricsValues(hasScope, condition, duration);
            }
            return normalizeMetricsValues(getMetricsQueryService().readMetricsValues(condition, duration), condition, duration);
        });
    }

    /**
     * Read entity list of required metrics and parent entity type.
     */
    public CompletableFuture<List<SelectedRecord>> sortMetrics(TopNCondition condition, Duration duration) {
        return queryAsync(() -> {
            if (!condition.senseScope()) {
                return Collections.emptyList();
            }
            return getQueryService().sortMetrics(condition, duration);
        });
    }

    /**
     * Read value in the given time duration, usually as a linear.
     *
     * @param labels the labels you need to query.
     */
    public CompletableFuture<List<MetricsValues>> readLabeledMetricsValues(MetricsCondition condition,
                                                        List<String> labels,
                                                        Duration duration) {
        return queryAsync(() -> {
            boolean hasScope = condition.senseScope();
            if (!hasScope || !condition.getEntity().isValid()) {
                return emptyLabeledMetricsValues(labels, hasScope, condition, duration);
            }
            List<KeyValue> labelList = new ArrayList<>();
            String labelValue = labels.stream().reduce((a, b) -> a + Const.COMMA + b).orElse("");
            labelList.add(new KeyValue(DataLabel.GENERAL_LABEL_NAME, labelValue));
            return normalizeLabeledMetricsValues(
                getMetricsQueryService().readLabeledMetricsValues(condition, labelList, duration),
                labels,
                condition,
                duration
            );
        });
    }

    /**
     * Heatmap is bucket based value statistic result.
     *
     * @return heapmap including the latency distribution {@link HeatMap#getBuckets()} {@link
     * HeatMap.HeatMapColumn#getValues()} follows this rule.
     * <pre>
     *      key = 0, represents [0, 100), value = count of requests in the latency range.
     *      key = 100, represents [100, 200), value = count of requests in the latency range.
     *      ...
     *      key = step * maxNumOfSteps, represents [step * maxNumOfSteps, MAX)
     * </pre>
     */
    public CompletableFuture<HeatMap> readHeatMap(MetricsCondition condition, Duration duration) {
        return queryAsync(() -> {
            boolean hasScope = condition.senseScope();
            if (!hasScope || !condition.getEntity().isValid()) {
                return emptyHeatMap(hasScope, condition, duration);
            }
            final HeatMap heatMap = getMetricsQueryService().readHeatMap(condition, duration);
            return heatMap == null ? emptyHeatMap(true, condition, duration) : heatMap;
        });
    }

    /**
     * Read the sampled records.
     *
     * @since 9.3.0 This query is replaced by {@link RecordQueryService#readRecords(RecordCondition, Duration)}
     */
    @Deprecated
    public CompletableFuture<List<SelectedRecord>> readSampledRecords(TopNCondition condition, Duration duration) {
        return queryAsync(() -> {
            RecordCondition recordCondition = new RecordCondition(condition);
            if (!recordCondition.senseScope() || !recordCondition.getParentEntity().isValid()) {
                return Collections.emptyList();
            }
            final List<Record> records = getRecordQueryService().readRecords(recordCondition, duration);
            return records.stream().filter(Objects::nonNull).map(Record::toSelectedRecord).collect(Collectors.toList());
        });
    }

    private MetricsValues emptyMetricsValues(final boolean hasScope,
                                             final MetricsCondition condition,
                                             final Duration duration) {
        final MetricsValues values = new MetricsValues();
        values.setValues(buildDurationPointValues(resolveEntityId(condition, hasScope), duration, null));
        return values;
    }

    private List<MetricsValues> emptyLabeledMetricsValues(final List<String> labels,
                                                          final boolean hasScope,
                                                          final MetricsCondition condition,
                                                          final Duration duration) {
        final List<MetricsValues> labeledValues = new ArrayList<>(labels.size());
        final String entityId = resolveEntityId(condition, hasScope);
        for (String label : labels) {
            MetricsValues values = new MetricsValues();
            values.setLabel(label);
            values.setValues(buildDurationPointValues(entityId, duration, null));
            labeledValues.add(values);
        }
        return labeledValues;
    }

    private MetricsValues normalizeMetricsValues(final MetricsValues values,
                                                 final MetricsCondition condition,
                                                 final Duration duration) {
        final MetricsValues normalized = values == null ? new MetricsValues() : values;
        normalized.setValues(buildDurationPointValues(resolveEntityId(condition, true), duration,
                                                      values == null ? null : values.getValues()));
        return normalized;
    }

    private List<MetricsValues> normalizeLabeledMetricsValues(final List<MetricsValues> values,
                                                              final List<String> labels,
                                                              final MetricsCondition condition,
                                                              final Duration duration) {
        final String entityId = resolveEntityId(condition, true);
        final Map<String, MetricsValues> valueMap = new LinkedHashMap<>();
        if (values != null) {
            for (MetricsValues value : values) {
                if (value != null) {
                    valueMap.putIfAbsent(value.getLabel(), value);
                }
            }
        }

        if (labels == null || labels.isEmpty()) {
            if (valueMap.isEmpty()) {
                return Collections.emptyList();
            }
            final List<MetricsValues> normalizedValues = new ArrayList<>(valueMap.size());
            for (MetricsValues value : valueMap.values()) {
                MetricsValues normalized = new MetricsValues();
                normalized.setLabel(value.getLabel());
                normalized.setValues(buildDurationPointValues(entityId, duration, value.getValues()));
                normalizedValues.add(normalized);
            }
            return normalizedValues;
        }

        final List<MetricsValues> normalizedValues = new ArrayList<>(labels.size());
        for (String label : labels) {
            final MetricsValues value = valueMap.get(label);
            MetricsValues normalized = new MetricsValues();
            normalized.setLabel(label);
            normalized.setValues(buildDurationPointValues(entityId, duration, value == null ? null : value.getValues()));
            normalizedValues.add(normalized);
        }
        return normalizedValues;
    }

    private IntValues buildDurationPointValues(final String entityId,
                                               final Duration duration,
                                               final IntValues actualValues) {
        final IntValues normalized = new IntValues();
        for (PointOfTime pointOfTime : duration.assembleDurationPoints()) {
            final String id = pointOfTime.id(entityId);
            normalized.addKVInt(actualValues == null ? new KVInt(id, EMPTY_METRIC_VALUE, true)
                                                     : actualValues.findValue(id, EMPTY_METRIC_VALUE));
        }
        return normalized;
    }

    private HeatMap emptyHeatMap(final boolean hasScope,
                                 final MetricsCondition condition,
                                 final Duration duration) {
        DataTable emptyData = new DataTable();
        emptyData.put("0", 0L);
        final String rawdata = emptyData.toStorageData();
        final HeatMap heatMap = new HeatMap();
        final String entityId = resolveEntityId(condition, hasScope);
        for (PointOfTime pointOfTime : duration.assembleDurationPoints()) {
            String id = pointOfTime.id(entityId);
            heatMap.buildColumn(id, rawdata, 0);
        }
        return heatMap;
    }

    private String resolveEntityId(final MetricsCondition condition, final boolean hasScope) {
        if (!hasScope) {
            return "UNKNOWN_METRIC_NAME";
        }
        if (condition == null || condition.getEntity() == null || !condition.getEntity().isValid()) {
            return "ILLEGAL_ENTITY";
        }
        return condition.getEntity().buildId();
    }
}
