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

package org.apache.skywalking.oap.server.analyzer.provider.trace.parser;

import com.google.protobuf.ByteString;
import org.apache.skywalking.apm.network.language.agent.v3.RefType;
import org.apache.skywalking.apm.network.language.agent.v3.SegmentObject;
import org.apache.skywalking.apm.network.language.agent.v3.SegmentReference;
import org.apache.skywalking.apm.network.language.agent.v3.SpanLayer;
import org.apache.skywalking.apm.network.language.agent.v3.SpanObject;
import org.apache.skywalking.apm.network.language.agent.v3.SpanType;
import org.apache.skywalking.oap.server.analyzer.provider.AnalyzerModuleConfig;
import org.apache.skywalking.oap.server.analyzer.provider.trace.parser.listener.AnalysisListener;
import org.apache.skywalking.oap.server.analyzer.provider.trace.parser.listener.AnalysisListenerFactory;
import org.apache.skywalking.oap.server.analyzer.provider.trace.parser.listener.EntryAnalysisListener;
import org.apache.skywalking.oap.server.analyzer.provider.trace.parser.listener.ExitAnalysisListener;
import org.apache.skywalking.oap.server.analyzer.provider.trace.parser.listener.FirstAnalysisListener;
import org.apache.skywalking.oap.server.analyzer.provider.trace.parser.listener.SegmentListener;
import org.apache.skywalking.oap.server.core.CoreModule;
import org.apache.skywalking.oap.server.core.analysis.IDManager;
import org.apache.skywalking.oap.server.core.analysis.TimeBucket;
import org.apache.skywalking.oap.server.core.analysis.manual.segment.SegmentDispatcher;
import org.apache.skywalking.oap.server.core.analysis.manual.segment.SegmentRecord;
import org.apache.skywalking.oap.server.core.analysis.worker.RecordStreamProcessor;
import org.apache.skywalking.oap.server.core.config.ConfigService;
import org.apache.skywalking.oap.server.core.config.NamingControl;
import org.apache.skywalking.oap.server.core.config.SearchableTracesTagsWatcher;
import org.apache.skywalking.oap.server.core.source.DefaultScopeDefine;
import org.apache.skywalking.oap.server.core.source.ISource;
import org.apache.skywalking.oap.server.core.source.Segment;
import org.apache.skywalking.oap.server.core.source.SourceReceiver;
import org.apache.skywalking.oap.server.core.storage.IBatchDAO;
import org.apache.skywalking.oap.server.core.storage.IRecordDAO;
import org.apache.skywalking.oap.server.core.storage.StorageDAO;
import org.apache.skywalking.oap.server.core.storage.StorageModule;
import org.apache.skywalking.oap.server.core.storage.model.Model;
import org.apache.skywalking.oap.server.core.storage.model.ModelRegistry;
import org.apache.skywalking.oap.server.library.client.request.InsertRequest;
import org.apache.skywalking.oap.server.library.module.ModuleDefineHolder;
import org.apache.skywalking.oap.server.library.module.ModuleManager;
import org.apache.skywalking.oap.server.library.module.ModuleProvider;
import org.apache.skywalking.oap.server.library.module.Service;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.Mockito;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class TraceSegmentConcurrentWriteConsistencyTest {

    private static final int CONCURRENT_SEGMENT_COUNT = 1200;
    private static final int CONCURRENT_THREAD_COUNT = 32;
    private static final String SERVICE_NAME = "test-service";
    private static final String INSTANCE_NAME = "test-instance";
    private static final String ENDPOINT_NAME = "/api/test";

    private ModuleManager moduleManager;
    private AnalyzerModuleConfig config;
    private CapturingSourceReceiver capturingReceiver;

    @BeforeEach
    void setUp() {
        moduleManager = mock(ModuleManager.class);
        config = new AnalyzerModuleConfig();
        config.setForceSampleErrorSegment(true);
        config.setTraceSamplingPolicyWatcher(null);

        capturingReceiver = new CapturingSourceReceiver();

        ModuleProvider moduleProvider = mock(ModuleProvider.class);
        ModuleDefineHolder moduleDefineHolder = mock(ModuleDefineHolder.class);

        NamingControl namingControl = new NamingControl(70, 70, 70);
        ConfigService configService = mock(ConfigService.class);
        SearchableTracesTagsWatcher tagsWatcher = mock(SearchableTracesTagsWatcher.class);
        when(tagsWatcher.getSearchableTags()).thenReturn(Collections.emptyList());
        when(configService.getSearchableTracesTags()).thenReturn(tagsWatcher);

        when(moduleManager.find(CoreModule.NAME)).thenReturn(moduleProvider);
        when(moduleProvider.getService(NamingControl.class)).thenReturn(namingControl);
        when(moduleProvider.getService(ConfigService.class)).thenReturn(configService);
        when(moduleProvider.getService(SourceReceiver.class)).thenReturn(capturingReceiver);

        when(moduleManager.find(StorageModule.NAME)).thenReturn(moduleProvider);
        IBatchDAO batchDAO = mock(IBatchDAO.class);
        when(moduleProvider.getService(IBatchDAO.class)).thenReturn(batchDAO);

        when(moduleDefineHolder.find(CoreModule.NAME)).thenReturn(moduleProvider);
        when(moduleDefineHolder.find(StorageModule.NAME)).thenReturn(moduleProvider);
    }

    @AfterEach
    void tearDown() {
        capturingReceiver.clear();
    }

    @Test
    @Timeout(value = 30, unit = TimeUnit.SECONDS)
    void testConcurrentSegmentSubmission_noDataLoss() throws Exception {
        SegmentParserListenerManager listenerManager = createListenerManager();
        SegmentParserServiceImpl service = new SegmentParserServiceImpl(moduleManager, config);
        service.setListenerManager(listenerManager);

        List<SegmentObject> segments = generateSegments(CONCURRENT_SEGMENT_COUNT);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(CONCURRENT_SEGMENT_COUNT);
        AtomicInteger errorCount = new AtomicInteger(0);

        ExecutorService executor = Executors.newFixedThreadPool(CONCURRENT_THREAD_COUNT);

        for (SegmentObject segment : segments) {
            executor.submit(() -> {
                try {
                    startLatch.await();
                    service.send(segment);
                } catch (Exception e) {
                    errorCount.incrementAndGet();
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        assertTrue(doneLatch.await(20, TimeUnit.SECONDS), "All segments should be processed within timeout");
        executor.shutdown();
        assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS));

        assertEquals(0, errorCount.get(), "No errors should occur during concurrent submission");

        List<Segment> receivedSegments = capturingReceiver.getReceivedSegments();
        assertEquals(CONCURRENT_SEGMENT_COUNT, receivedSegments.size(),
            "All submitted segments must be received by SourceReceiver without data loss");
    }

    @Test
    @Timeout(value = 30, unit = TimeUnit.SECONDS)
    void testConcurrentSegmentSubmission_spanOrderCorrect() throws Exception {
        SegmentParserListenerManager listenerManager = createListenerManager();
        SegmentParserServiceImpl service = new SegmentParserServiceImpl(moduleManager, config);
        service.setListenerManager(listenerManager);

        List<SegmentObject> segments = generateSegmentsWithOrderedSpans(CONCURRENT_SEGMENT_COUNT);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(CONCURRENT_SEGMENT_COUNT);
        AtomicInteger errorCount = new AtomicInteger(0);

        ExecutorService executor = Executors.newFixedThreadPool(CONCURRENT_THREAD_COUNT);

        for (SegmentObject segment : segments) {
            executor.submit(() -> {
                try {
                    startLatch.await();
                    service.send(segment);
                } catch (Exception e) {
                    errorCount.incrementAndGet();
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        assertTrue(doneLatch.await(20, TimeUnit.SECONDS));
        executor.shutdown();
        assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS));

        assertEquals(0, errorCount.get());

        Map<String, SegmentObject> originalById = new HashMap<>();
        for (SegmentObject seg : segments) {
            originalById.put(seg.getTraceSegmentId(), seg);
        }

        for (Segment received : capturingReceiver.getReceivedSegments()) {
            SegmentObject original = originalById.get(received.getSegmentId());
            assertNotNull(original, "Each received segment must match an original submission");

            List<SpanObject> originalSpans = original.getSpansList();
            assertEquals(originalSpans.size(), countSpansInBinary(received),
                "Span count must be consistent between original and received segment");

            for (int i = 0; i < originalSpans.size() - 1; i++) {
                assertTrue(originalSpans.get(i).getSpanId() <= originalSpans.get(i + 1).getSpanId(),
                    "Spans must maintain their original spanId ordering: segment=" + original.getTraceSegmentId());
            }
        }
    }

    @Test
    @Timeout(value = 30, unit = TimeUnit.SECONDS)
    void testConcurrentSegmentSubmission_traceIntegrityConsistent() throws Exception {
        SegmentParserListenerManager listenerManager = createListenerManager();
        SegmentParserServiceImpl service = new SegmentParserServiceImpl(moduleManager, config);
        service.setListenerManager(listenerManager);

        String sharedTraceId = "shared-trace-" + System.nanoTime();
        List<SegmentObject> segments = generateSegmentsForSameTrace(CONCURRENT_SEGMENT_COUNT, sharedTraceId);

        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(CONCURRENT_SEGMENT_COUNT);
        AtomicInteger errorCount = new AtomicInteger(0);

        ExecutorService executor = Executors.newFixedThreadPool(CONCURRENT_THREAD_COUNT);

        for (SegmentObject segment : segments) {
            executor.submit(() -> {
                try {
                    startLatch.await();
                    service.send(segment);
                } catch (Exception e) {
                    errorCount.incrementAndGet();
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        assertTrue(doneLatch.await(20, TimeUnit.SECONDS));
        executor.shutdown();
        assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS));

        assertEquals(0, errorCount.get());

        List<Segment> receivedSegments = capturingReceiver.getReceivedSegments();
        assertEquals(CONCURRENT_SEGMENT_COUNT, receivedSegments.size(),
            "All segments of the same trace must be persisted");

        for (Segment received : receivedSegments) {
            assertEquals(sharedTraceId, received.getTraceId(),
                "All segments of the same trace must share the same traceId");
            assertNotNull(received.getSegmentId(), "Segment ID must not be null");
            assertNotNull(received.getServiceId(), "Service ID must not be null");
            assertTrue(received.getStartTime() > 0, "Start time must be valid");
            assertTrue(received.getLatency() >= 0, "Latency must be non-negative");
        }

        Map<String, List<Segment>> byTraceId = receivedSegments.stream()
            .collect(Collectors.groupingBy(Segment::getTraceId));
        assertEquals(1, byTraceId.size(), "All segments should belong to exactly one trace");
        assertEquals(CONCURRENT_SEGMENT_COUNT, byTraceId.get(sharedTraceId).size(),
            "All segments of the trace must be accounted for");
    }

    @Test
    @Timeout(value = 30, unit = TimeUnit.SECONDS)
    void testConcurrentSegmentSubmission_dispatcherToStorageWrite() throws Exception {
        CapturingStorageDAO capturingStorage = new CapturingStorageDAO();
        setupRecordStreamProcessorWithMockStorage(capturingStorage);

        SegmentDispatcher dispatcher = new SegmentDispatcher();

        List<Segment> segments = generateSourceSegments(CONCURRENT_SEGMENT_COUNT);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(CONCURRENT_SEGMENT_COUNT);
        AtomicInteger errorCount = new AtomicInteger(0);

        ExecutorService executor = Executors.newFixedThreadPool(CONCURRENT_THREAD_COUNT);

        for (Segment segment : segments) {
            executor.submit(() -> {
                try {
                    startLatch.await();
                    dispatcher.dispatch(segment);
                } catch (Exception e) {
                    errorCount.incrementAndGet();
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        assertTrue(doneLatch.await(20, TimeUnit.SECONDS));
        executor.shutdown();
        assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS));

        assertEquals(0, errorCount.get());

        List<SegmentRecord> storedRecords = capturingStorage.getInsertedRecords();
        assertEquals(CONCURRENT_SEGMENT_COUNT, storedRecords.size(),
            "All dispatched segments must reach the storage layer without data loss");
    }

    @Test
    @Timeout(value = 30, unit = TimeUnit.SECONDS)
    void testConcurrentSegmentSubmission_fullPipelineConsistency() throws Exception {
        CapturingStorageDAO capturingStorage = new CapturingStorageDAO();
        setupRecordStreamProcessorWithMockStorage(capturingStorage);

        SegmentParserListenerManager listenerManager = createListenerManager();
        SegmentParserServiceImpl service = new SegmentParserServiceImpl(moduleManager, config);
        service.setListenerManager(listenerManager);

        List<SegmentObject> segments = generateSegments(CONCURRENT_SEGMENT_COUNT);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(CONCURRENT_SEGMENT_COUNT);
        AtomicInteger errorCount = new AtomicInteger(0);

        ExecutorService executor = Executors.newFixedThreadPool(CONCURRENT_THREAD_COUNT);

        for (SegmentObject segment : segments) {
            executor.submit(() -> {
                try {
                    startLatch.await();
                    service.send(segment);
                } catch (Exception e) {
                    errorCount.incrementAndGet();
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        assertTrue(doneLatch.await(20, TimeUnit.SECONDS));
        executor.shutdown();
        assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS));

        assertEquals(0, errorCount.get());

        List<Segment> receiverSegments = capturingReceiver.getReceivedSegments();
        assertEquals(CONCURRENT_SEGMENT_COUNT, receiverSegments.size(),
            "SourceReceiver must receive all segments");

        List<SegmentRecord> storedRecords = capturingStorage.getInsertedRecords();
        assertEquals(CONCURRENT_SEGMENT_COUNT, storedRecords.size(),
            "Storage layer must persist all segment records");

        Map<String, SegmentRecord> recordBySegmentId = new ConcurrentHashMap<>();
        for (SegmentRecord record : storedRecords) {
            recordBySegmentId.put(record.getSegmentId(), record);
        }

        for (Segment source : receiverSegments) {
            SegmentRecord record = recordBySegmentId.get(source.getSegmentId());
            assertNotNull(record, "Each source segment must have a corresponding storage record: " + source.getSegmentId());
            assertEquals(source.getTraceId(), record.getTraceId(), "Trace ID must be consistent");
            assertEquals(source.getServiceId(), record.getServiceId(), "Service ID must be consistent");
            assertEquals(source.getStartTime(), record.getStartTime(), "Start time must be consistent");
            assertEquals(source.getLatency(), record.getLatency(), "Latency must be consistent");
            assertEquals(source.getIsError(), record.getIsError(), "Error status must be consistent");
        }
    }

    @Test
    @Timeout(value = 30, unit = TimeUnit.SECONDS)
    void testConcurrentSegmentSubmission_crossThreadReferences() throws Exception {
        SegmentParserListenerManager listenerManager = createListenerManager();
        SegmentParserServiceImpl service = new SegmentParserServiceImpl(moduleManager, config);
        service.setListenerManager(listenerManager);

        String traceId = "cross-thread-trace-" + System.nanoTime();
        List<SegmentObject> segments = generateCrossThreadSegments(CONCURRENT_SEGMENT_COUNT, traceId);

        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(CONCURRENT_SEGMENT_COUNT);
        AtomicInteger errorCount = new AtomicInteger(0);

        ExecutorService executor = Executors.newFixedThreadPool(CONCURRENT_THREAD_COUNT);

        for (SegmentObject segment : segments) {
            executor.submit(() -> {
                try {
                    startLatch.await();
                    service.send(segment);
                } catch (Exception e) {
                    errorCount.incrementAndGet();
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        assertTrue(doneLatch.await(20, TimeUnit.SECONDS));
        executor.shutdown();
        assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS));

        assertEquals(0, errorCount.get());

        List<Segment> receivedSegments = capturingReceiver.getReceivedSegments();
        assertEquals(CONCURRENT_SEGMENT_COUNT, receivedSegments.size(),
            "All cross-thread referenced segments must be received");

        for (Segment received : receivedSegments) {
            assertEquals(traceId, received.getTraceId(),
                "Cross-thread segments must share the same traceId");
        }
    }

    @Test
    @Timeout(value = 30, unit = TimeUnit.SECONDS)
    void testConcurrentSegmentSubmission_errorSegmentsNotDropped() throws Exception {
        SegmentParserListenerManager listenerManager = createListenerManager();
        SegmentParserServiceImpl service = new SegmentParserServiceImpl(moduleManager, config);
        service.setListenerManager(listenerManager);

        List<SegmentObject> segments = generateErrorSegments(CONCURRENT_SEGMENT_COUNT);

        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(CONCURRENT_SEGMENT_COUNT);
        AtomicInteger errorCount = new AtomicInteger(0);

        ExecutorService executor = Executors.newFixedThreadPool(CONCURRENT_THREAD_COUNT);

        for (SegmentObject segment : segments) {
            executor.submit(() -> {
                try {
                    startLatch.await();
                    service.send(segment);
                } catch (Exception e) {
                    errorCount.incrementAndGet();
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        assertTrue(doneLatch.await(20, TimeUnit.SECONDS));
        executor.shutdown();
        assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS));

        assertEquals(0, errorCount.get());

        List<Segment> receivedSegments = capturingReceiver.getReceivedSegments();
        assertEquals(CONCURRENT_SEGMENT_COUNT, receivedSegments.size(),
            "Error segments must not be dropped when forceSampleErrorSegment is true");

        for (Segment received : receivedSegments) {
            assertEquals(1, received.getIsError(),
                "Error segments must have isError=1");
        }
    }

    @Test
    @Timeout(value = 30, unit = TimeUnit.SECONDS)
    void testConcurrentSegmentSubmission_noDuplicateWrites() throws Exception {
        CapturingStorageDAO capturingStorage = new CapturingStorageDAO();
        setupRecordStreamProcessorWithMockStorage(capturingStorage);

        SegmentDispatcher dispatcher = new SegmentDispatcher();

        List<Segment> segments = generateSourceSegments(CONCURRENT_SEGMENT_COUNT);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(CONCURRENT_SEGMENT_COUNT);
        AtomicInteger errorCount = new AtomicInteger(0);

        ExecutorService executor = Executors.newFixedThreadPool(CONCURRENT_THREAD_COUNT);

        for (Segment segment : segments) {
            executor.submit(() -> {
                try {
                    startLatch.await();
                    dispatcher.dispatch(segment);
                } catch (Exception e) {
                    errorCount.incrementAndGet();
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        assertTrue(doneLatch.await(20, TimeUnit.SECONDS));
        executor.shutdown();
        assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS));

        assertEquals(0, errorCount.get());

        List<SegmentRecord> storedRecords = capturingStorage.getInsertedRecords();
        assertEquals(CONCURRENT_SEGMENT_COUNT, storedRecords.size(),
            "Each segment must produce exactly one storage write, no duplicates");

        Map<String, Long> segmentIdCounts = storedRecords.stream()
            .collect(Collectors.groupingBy(SegmentRecord::getSegmentId, Collectors.counting()));
        for (Map.Entry<String, Long> entry : segmentIdCounts.entrySet()) {
            assertEquals(1, entry.getValue(),
                "Segment ID " + entry.getKey() + " must appear exactly once in storage");
        }
    }

    private SegmentParserListenerManager createListenerManager() {
        SegmentParserListenerManager manager = new SegmentParserListenerManager();
        manager.add(new CapturingAnalysisListenerFactory(capturingReceiver));
        return manager;
    }

    private List<SegmentObject> generateSegments(int count) {
        List<SegmentObject> segments = new ArrayList<>(count);
        long baseTime = System.currentTimeMillis();
        for (int i = 0; i < count; i++) {
            String traceId = "trace-" + i;
            String segmentId = "segment-" + i;
            segments.add(buildSegmentObject(segmentId, traceId, SERVICE_NAME, INSTANCE_NAME, baseTime + i, false));
        }
        return segments;
    }

    private List<SegmentObject> generateSegmentsWithOrderedSpans(int count) {
        List<SegmentObject> segments = new ArrayList<>(count);
        long baseTime = System.currentTimeMillis();
        for (int i = 0; i < count; i++) {
            String traceId = "trace-ordered-" + i;
            String segmentId = "segment-ordered-" + i;
            segments.add(buildSegmentObjectWithMultipleSpans(segmentId, traceId, SERVICE_NAME, INSTANCE_NAME, baseTime + i, 5));
        }
        return segments;
    }

    private List<SegmentObject> generateSegmentsForSameTrace(int count, String traceId) {
        List<SegmentObject> segments = new ArrayList<>(count);
        long baseTime = System.currentTimeMillis();
        for (int i = 0; i < count; i++) {
            String segmentId = "segment-shared-" + i;
            String instanceName = INSTANCE_NAME + "-" + (i % 10);
            segments.add(buildSegmentObject(segmentId, traceId, SERVICE_NAME, instanceName, baseTime + i, false));
        }
        return segments;
    }

    private List<SegmentObject> generateCrossThreadSegments(int count, String traceId) {
        List<SegmentObject> segments = new ArrayList<>(count);
        long baseTime = System.currentTimeMillis();
        for (int i = 0; i < count; i++) {
            String segmentId = "segment-cross-" + i;
            String parentSegmentId = "segment-cross-" + Math.max(0, i - 1);
            segments.add(buildSegmentObjectWithRef(segmentId, traceId, SERVICE_NAME, INSTANCE_NAME,
                baseTime + i, parentSegmentId, i > 0));
        }
        return segments;
    }

    private List<SegmentObject> generateErrorSegments(int count) {
        List<SegmentObject> segments = new ArrayList<>(count);
        long baseTime = System.currentTimeMillis();
        for (int i = 0; i < count; i++) {
            String traceId = "trace-error-" + i;
            String segmentId = "segment-error-" + i;
            segments.add(buildSegmentObject(segmentId, traceId, SERVICE_NAME, INSTANCE_NAME, baseTime + i, true));
        }
        return segments;
    }

    private List<Segment> generateSourceSegments(int count) {
        List<Segment> segments = new ArrayList<>(count);
        long baseTime = System.currentTimeMillis();
        String serviceId = IDManager.ServiceID.buildId(SERVICE_NAME, true);
        String instanceId = IDManager.ServiceInstanceID.buildId(serviceId, INSTANCE_NAME);
        String endpointId = IDManager.EndpointID.buildId(serviceId, ENDPOINT_NAME);

        for (int i = 0; i < count; i++) {
            Segment segment = new Segment();
            segment.setSegmentId("source-segment-" + i);
            segment.setTraceId("source-trace-" + i);
            segment.setServiceId(serviceId);
            segment.setServiceInstanceId(instanceId);
            segment.setEndpointId(endpointId);
            segment.setStartTime(baseTime + i);
            segment.setLatency(100 + i);
            segment.setIsError(0);
            segment.setDataBinary(new byte[]{1, 2, 3});
            segment.setTimeBucket(TimeBucket.getRecordTimeBucket(baseTime + i));
            segments.add(segment);
        }
        return segments;
    }

    private SegmentObject buildSegmentObject(String segmentId, String traceId, String service,
                                              String instance, long startTime, boolean isError) {
        SpanObject.Builder spanBuilder = SpanObject.newBuilder()
            .setSpanId(0)
            .setParentSpanId(-1)
            .setStartTime(startTime)
            .setEndTime(startTime + 100)
            .setOperationName(ENDPOINT_NAME)
            .setSpanType(SpanType.Entry)
            .setSpanLayer(SpanLayer.Http)
            .setIsError(isError)
            .setComponentId(6000);

        return SegmentObject.newBuilder()
            .setTraceId(traceId)
            .setTraceSegmentId(segmentId)
            .setService(service)
            .setServiceInstance(instance)
            .addSpans(spanBuilder.build())
            .build();
    }

    private SegmentObject buildSegmentObjectWithMultipleSpans(String segmentId, String traceId, String service,
                                                               String instance, long startTime, int spanCount) {
        List<SpanObject> spans = new ArrayList<>(spanCount);
        for (int i = 0; i < spanCount; i++) {
            SpanType type;
            if (i == 0) {
                type = SpanType.Entry;
            } else if (i == spanCount - 1) {
                type = SpanType.Exit;
            } else {
                type = SpanType.Local;
            }
            SpanObject.Builder spanBuilder = SpanObject.newBuilder()
                .setSpanId(i)
                .setParentSpanId(i - 1)
                .setStartTime(startTime + i * 10)
                .setEndTime(startTime + i * 10 + 10)
                .setOperationName(ENDPOINT_NAME + "-span-" + i)
                .setSpanType(type)
                .setSpanLayer(SpanLayer.Http)
                .setIsError(false)
                .setComponentId(6000);
            spans.add(spanBuilder.build());
        }

        return SegmentObject.newBuilder()
            .setTraceId(traceId)
            .setTraceSegmentId(segmentId)
            .setService(service)
            .setServiceInstance(instance)
            .addAllSpans(spans)
            .build();
    }

    private SegmentObject buildSegmentObjectWithRef(String segmentId, String traceId, String service,
                                                     String instance, long startTime,
                                                     String parentSegmentId, boolean hasRef) {
        SpanObject.Builder spanBuilder = SpanObject.newBuilder()
            .setSpanId(0)
            .setParentSpanId(-1)
            .setStartTime(startTime)
            .setEndTime(startTime + 100)
            .setOperationName(ENDPOINT_NAME)
            .setSpanType(SpanType.Entry)
            .setSpanLayer(SpanLayer.Http)
            .setIsError(false)
            .setComponentId(6000);

        if (hasRef) {
            SegmentReference ref = SegmentReference.newBuilder()
                .setRefType(RefType.CrossThread)
                .setTraceId(traceId)
                .setParentTraceSegmentId(parentSegmentId)
                .setParentSpanId(0)
                .setParentService(service)
                .setParentServiceInstance(instance)
                .setParentEndpoint(ENDPOINT_NAME)
                .build();
            spanBuilder.addRefs(ref);
        }

        return SegmentObject.newBuilder()
            .setTraceId(traceId)
            .setTraceSegmentId(segmentId)
            .setService(service)
            .setServiceInstance(instance)
            .addSpans(spanBuilder.build())
            .build();
    }

    private int countSpansInBinary(Segment segment) {
        try {
            if (segment.getDataBinary() != null && segment.getDataBinary().length > 0) {
                SegmentObject obj = SegmentObject.parseFrom(segment.getDataBinary());
                return obj.getSpansCount();
            }
        } catch (Exception ignored) {
        }
        return -1;
    }

    private void setupRecordStreamProcessorWithMockStorage(CapturingStorageDAO capturingStorage) throws Exception {
        ModuleManager mockManager = mock(ModuleManager.class);
        ModuleProvider mockProvider = mock(ModuleProvider.class);
        ModuleDefineHolder mockHolder = mock(ModuleDefineHolder.class);

        when(mockManager.find(StorageModule.NAME)).thenReturn(mockProvider);
        when(mockHolder.find(StorageModule.NAME)).thenReturn(mockProvider);
        when(mockHolder.find(CoreModule.NAME)).thenReturn(mockProvider);

        IBatchDAO mockBatchDAO = mock(IBatchDAO.class);
        doAnswer(invocation -> {
            InsertRequest request = invocation.getArgument(0);
            return null;
        }).when(mockBatchDAO).insert(any(InsertRequest.class));
        when(mockProvider.getService(IBatchDAO.class)).thenReturn(mockBatchDAO);

        IRecordDAO mockRecordDAO = capturingStorage;
        when(mockProvider.getService(IRecordDAO.class)).thenReturn(mockRecordDAO);
        when(mockProvider.getService(StorageDAO.class)).thenReturn(capturingStorage);
        when(mockProvider.getService(ModelRegistry.class)).thenReturn(mock(ModelRegistry.class));

        RecordStreamProcessor.getInstance().setRecordDataTTL(3);
    }

    static class CapturingSourceReceiver implements SourceReceiver {

        private final CopyOnWriteArrayList<Segment> receivedSegments = new CopyOnWriteArrayList<>();

        @Override
        public void receive(ISource source) {
            if (source instanceof Segment) {
                receivedSegments.add((Segment) source);
            }
        }

        @Override
        public org.apache.skywalking.oap.server.core.analysis.DispatcherDetectorListener getDispatcherDetectorListener() {
            return null;
        }

        List<Segment> getReceivedSegments() {
            return Collections.unmodifiableList(receivedSegments);
        }

        void clear() {
            receivedSegments.clear();
        }
    }

    static class CapturingAnalysisListenerFactory implements AnalysisListenerFactory {

        private final CapturingSourceReceiver sourceReceiver;

        CapturingAnalysisListenerFactory(CapturingSourceReceiver sourceReceiver) {
            this.sourceReceiver = sourceReceiver;
        }

        @Override
        public AnalysisListener create(ModuleManager moduleManager, AnalyzerModuleConfig config) {
            return new CapturingAnalysisListener(sourceReceiver);
        }
    }

    static class CapturingAnalysisListener implements SegmentListener, EntryAnalysisListener,
                                                      FirstAnalysisListener, ExitAnalysisListener {

        private final CapturingSourceReceiver sourceReceiver;
        private final Segment segment = new Segment();
        private String serviceName;
        private String serviceId;
        private String endpointId;
        private String endpointName;
        private long startTimestamp;
        private long endTimestamp;
        private int duration;
        private boolean isError;

        CapturingAnalysisListener(CapturingSourceReceiver sourceReceiver) {
            this.sourceReceiver = sourceReceiver;
        }

        @Override
        public boolean containsPoint(Point point) {
            return true;
        }

        @Override
        public void parseSegment(SegmentObject segmentObject) {
            segment.setTraceId(segmentObject.getTraceId());
            segmentObject.getSpansList().forEach(span -> {
                if (startTimestamp == 0 || startTimestamp > span.getStartTime()) {
                    startTimestamp = span.getStartTime();
                }
                if (span.getEndTime() > endTimestamp) {
                    endTimestamp = span.getEndTime();
                }
                isError = isError || span.getIsError();
            });
            duration = (int) (endTimestamp - startTimestamp);
        }

        @Override
        public void parseFirst(SpanObject span, SegmentObject segmentObject) {
            if (serviceName == null) {
                serviceName = segmentObject.getService();
                serviceId = IDManager.ServiceID.buildId(serviceName, true);
            }
            segment.setSegmentId(segmentObject.getTraceSegmentId());
            segment.setServiceId(serviceId);
            segment.setServiceInstanceId(
                IDManager.ServiceInstanceID.buildId(serviceId, segmentObject.getServiceInstance()));
            segment.setLatency(duration);
            segment.setStartTime(startTimestamp);
            segment.setTimeBucket(TimeBucket.getRecordTimeBucket(startTimestamp));
            segment.setIsError(isError ? 1 : 0);
            segment.setDataBinary(segmentObject.toByteArray());
            endpointName = span.getOperationName();
            endpointId = IDManager.EndpointID.buildId(serviceId, endpointName);
        }

        @Override
        public void parseEntry(SpanObject span, SegmentObject segmentObject) {
            if (serviceName == null) {
                serviceName = segmentObject.getService();
                serviceId = IDManager.ServiceID.buildId(serviceName, true);
            }
            endpointName = span.getOperationName();
            endpointId = IDManager.EndpointID.buildId(serviceId, endpointName);
        }

        @Override
        public void parseExit(SpanObject span, SegmentObject segmentObject) {
        }

        @Override
        public void build() {
            segment.setEndpointId(endpointId);
            sourceReceiver.receive(segment);
        }
    }

    static class CapturingStorageDAO implements StorageDAO, IRecordDAO {

        private final CopyOnWriteArrayList<SegmentRecord> insertedRecords = new CopyOnWriteArrayList<>();

        @Override
        public IRecordDAO newRecordDao(StorageBuilder storageBuilder) {
            return this;
        }

        @Override
        public InsertRequest prepareBatchInsert(Model model, Record record) throws IOException {
            if (record instanceof SegmentRecord) {
                insertedRecords.add((SegmentRecord) record);
            }
            return mock(InsertRequest.class);
        }

        List<SegmentRecord> getInsertedRecords() {
            return Collections.unmodifiableList(insertedRecords);
        }
    }
}
