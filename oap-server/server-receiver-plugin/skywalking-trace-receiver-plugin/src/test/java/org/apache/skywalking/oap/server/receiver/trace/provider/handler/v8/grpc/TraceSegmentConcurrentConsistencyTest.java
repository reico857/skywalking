package org.apache.skywalking.oap.server.receiver.trace.provider.handler.v8.grpc;

import io.grpc.stub.StreamObserver;
import java.io.IOException;
import java.lang.reflect.Field;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.apache.skywalking.apm.network.common.v3.Commands;
import org.apache.skywalking.apm.network.common.v3.KeyStringValuePair;
import org.apache.skywalking.apm.network.language.agent.v3.SegmentObject;
import org.apache.skywalking.apm.network.language.agent.v3.SpanObject;
import org.apache.skywalking.apm.network.language.agent.v3.SpanType;
import org.apache.skywalking.oap.server.analyzer.module.AnalyzerModule;
import org.apache.skywalking.oap.server.analyzer.provider.AnalyzerModuleConfig;
import org.apache.skywalking.oap.server.analyzer.provider.trace.TraceSamplingPolicyWatcher;
import org.apache.skywalking.oap.server.analyzer.provider.trace.parser.ISegmentParserService;
import org.apache.skywalking.oap.server.analyzer.provider.trace.parser.SegmentParserListenerManager;
import org.apache.skywalking.oap.server.analyzer.provider.trace.parser.SegmentParserServiceImpl;
import org.apache.skywalking.oap.server.analyzer.provider.trace.parser.listener.SegmentAnalysisListener;
import org.apache.skywalking.oap.server.core.CoreModule;
import org.apache.skywalking.oap.server.core.analysis.Stream;
import org.apache.skywalking.oap.server.core.analysis.manual.segment.SegmentDispatcher;
import org.apache.skywalking.oap.server.core.analysis.manual.segment.SegmentRecord;
import org.apache.skywalking.oap.server.core.analysis.record.Record;
import org.apache.skywalking.oap.server.core.analysis.worker.RecordStreamProcessor;
import org.apache.skywalking.oap.server.core.config.ConfigService;
import org.apache.skywalking.oap.server.core.config.NamingControl;
import org.apache.skywalking.oap.server.core.config.SearchableTracesTagsWatcher;
import org.apache.skywalking.oap.server.core.config.group.EndpointNameGrouping;
import org.apache.skywalking.oap.server.core.source.DispatcherDetectorListener;
import org.apache.skywalking.oap.server.core.source.ISource;
import org.apache.skywalking.oap.server.core.source.Segment;
import org.apache.skywalking.oap.server.core.source.SourceReceiver;
import org.apache.skywalking.oap.server.core.storage.DAO;
import org.apache.skywalking.oap.server.core.storage.IBatchDAO;
import org.apache.skywalking.oap.server.core.storage.IManagementDAO;
import org.apache.skywalking.oap.server.core.storage.IMetricsDAO;
import org.apache.skywalking.oap.server.core.storage.INoneStreamDAO;
import org.apache.skywalking.oap.server.core.storage.IRecordDAO;
import org.apache.skywalking.oap.server.core.storage.StorageBuilderFactory;
import org.apache.skywalking.oap.server.core.storage.StorageDAO;
import org.apache.skywalking.oap.server.core.storage.StorageException;
import org.apache.skywalking.oap.server.core.storage.StorageModule;
import org.apache.skywalking.oap.server.core.storage.annotation.Storage;
import org.apache.skywalking.oap.server.core.storage.model.Model;
import org.apache.skywalking.oap.server.core.storage.model.ModelRegistry;
import org.apache.skywalking.oap.server.core.storage.model.StorageManipulationOpt;
import org.apache.skywalking.oap.server.core.storage.type.StorageBuilder;
import org.apache.skywalking.oap.server.library.client.request.InsertRequest;
import org.apache.skywalking.oap.server.library.client.request.PrepareRequest;
import org.apache.skywalking.oap.server.library.module.ModuleManager;
import org.apache.skywalking.oap.server.library.module.ModuleNotFoundRuntimeException;
import org.apache.skywalking.oap.server.library.module.ModuleProviderHolder;
import org.apache.skywalking.oap.server.library.module.ModuleServiceHolder;
import org.apache.skywalking.oap.server.library.module.Service;
import org.apache.skywalking.oap.server.telemetry.TelemetryModule;
import org.apache.skywalking.oap.server.telemetry.api.CounterMetrics;
import org.apache.skywalking.oap.server.telemetry.api.HistogramMetrics;
import org.apache.skywalking.oap.server.telemetry.api.MetricsCreator;
import org.apache.skywalking.oap.server.telemetry.api.MetricsTag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

class TraceSegmentConcurrentConsistencyTest {
    private static final int SEGMENT_COUNT = 1536;
    private static final int TRACE_COUNT = 96;
    private static final int QUEUE_CONSUMER_COUNT = 8;
    private static final Duration AWAIT_TIMEOUT = Duration.ofSeconds(30);

    @AfterEach
    void tearDown() throws Exception {
        resetRecordWorkers();
    }

    @Test
    void shouldPreserveDataSpanOrderAndTraceIntegrityUnderConcurrentReports() throws Exception {
        try (TestContext context = new TestContext(SEGMENT_COUNT)) {
            List<SegmentObject> segments = IntStream.range(0, SEGMENT_COUNT)
                                                   .mapToObj(this::newSegment)
                                                   .collect(Collectors.toList());
            Map<String, SegmentObject> expectedBySegmentId = segments.stream()
                                                                     .collect(Collectors.toMap(
                                                                         SegmentObject::getTraceSegmentId,
                                                                         segment -> segment
                                                                     ));
            Map<String, Set<String>> expectedTraceSegments = traceSegments(expectedBySegmentId.values());

            ExecutorService executor = Executors.newFixedThreadPool(64);
            CountDownLatch ready = new CountDownLatch(SEGMENT_COUNT);
            CountDownLatch start = new CountDownLatch(1);
            CountDownLatch finished = new CountDownLatch(SEGMENT_COUNT);

            for (SegmentObject segment : segments) {
                executor.execute(() -> {
                    ready.countDown();
                    await(start);
                    context.handler.collect(NoopCommandsObserver.INSTANCE).onNext(segment);
                    finished.countDown();
                });
            }

            assertTrue(ready.await(AWAIT_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS));
            start.countDown();
            assertTrue(finished.await(AWAIT_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS));
            executor.shutdown();
            assertTrue(executor.awaitTermination(AWAIT_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS));
            assertTrue(context.queue.awaitProcessed(AWAIT_TIMEOUT));

            Map<String, SegmentRecord> storedRecords = context.storage.snapshot();
            assertEquals(SEGMENT_COUNT, context.queue.enqueuedCount());
            assertEquals(SEGMENT_COUNT, context.queue.consumedCount());
            assertEquals(SEGMENT_COUNT, context.receiver.segmentCount());
            assertEquals(SEGMENT_COUNT, context.storage.insertCount());
            assertEquals(SEGMENT_COUNT, storedRecords.size());

            for (Map.Entry<String, SegmentRecord> entry : storedRecords.entrySet()) {
                SegmentObject expected = expectedBySegmentId.get(entry.getKey());
                SegmentObject stored = SegmentObject.parseFrom(entry.getValue().getDataBinary());
                assertEquals(expected, stored);
                assertEquals(spanIds(expected), spanIds(stored));
            }

            Map<String, Set<String>> actualTraceSegments = traceSegments(storedRecords.values()
                                                                                      .stream()
                                                                                      .map(record -> {
                                                                                          try {
                                                                                              return SegmentObject.parseFrom(
                                                                                                  record.getDataBinary());
                                                                                          } catch (IOException e) {
                                                                                              throw new IllegalStateException(
                                                                                                  e);
                                                                                          }
                                                                                      })
                                                                                      .collect(Collectors.toList()));
            assertEquals(expectedTraceSegments, actualTraceSegments);
        }
    }

    private SegmentObject newSegment(int index) {
        long baseTime = System.currentTimeMillis() + index * 10L;
        return SegmentObject.newBuilder()
                            .setTraceId("trace-" + (index % TRACE_COUNT))
                            .setTraceSegmentId("segment-" + index)
                            .setService("concurrency-service")
                            .setServiceInstance("instance-" + (index % 32))
                            .addSpans(newSpan(0, -1, SpanType.Entry, "/entry/" + (index % 16), baseTime, baseTime + 15,
                                              index))
                            .addSpans(newSpan(1, 0, SpanType.Local, "local-" + index, baseTime + 1, baseTime + 7,
                                              index))
                            .addSpans(newSpan(2, 1, SpanType.Exit, "exit-" + index, baseTime + 8, baseTime + 12,
                                              index))
                            .addSpans(newSpan(3, 2, SpanType.Local, "local-tail-" + index, baseTime + 13,
                                              baseTime + 15, index))
                            .build();
    }

    private SpanObject newSpan(int spanId,
                               int parentSpanId,
                               SpanType spanType,
                               String operationName,
                               long startTime,
                               long endTime,
                               int index) {
        return SpanObject.newBuilder()
                         .setSpanId(spanId)
                         .setParentSpanId(parentSpanId)
                         .setSpanType(spanType)
                         .setOperationName(operationName)
                         .setStartTime(startTime)
                         .setEndTime(endTime)
                         .addTags(KeyStringValuePair.newBuilder().setKey("tenant").setValue("tenant-" + (index % 8)).build())
                         .addTags(KeyStringValuePair.newBuilder().setKey("region").setValue("region-" + (index % 4)).build())
                         .build();
    }

    private Map<String, Set<String>> traceSegments(Iterable<SegmentObject> segments) {
        Map<String, Set<String>> segmentsByTrace = new HashMap<>();
        for (SegmentObject segment : segments) {
            segmentsByTrace.computeIfAbsent(segment.getTraceId(), ignored -> new TreeSet<>())
                           .add(segment.getTraceSegmentId());
        }
        return segmentsByTrace;
    }

    private List<Integer> spanIds(SegmentObject segment) {
        return segment.getSpansList().stream().map(SpanObject::getSpanId).collect(Collectors.toList());
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private static void resetRecordWorkers() throws Exception {
        Field workersField = RecordStreamProcessor.class.getDeclaredField("workers");
        workersField.setAccessible(true);
        Map<Class<? extends Record>, ?> workers = (Map<Class<? extends Record>, ?>) workersField.get(
            RecordStreamProcessor.getInstance());
        workers.clear();
    }

    private static final class TestContext implements AutoCloseable {
        private final EmbeddedSegmentStorage storage = new EmbeddedSegmentStorage();
        private final DispatchingSourceReceiver receiver = new DispatchingSourceReceiver();
        private final QueuedSegmentParserService queue;
        private final TraceSegmentReportServiceHandler handler;

        private TestContext(int expectedSegments) throws Exception {
            TestModuleManager moduleManager = new TestModuleManager();

            ModuleServiceHolder coreProvider = new TestModuleProvider();
            ModuleServiceHolder storageProvider = new TestModuleProvider();
            ModuleServiceHolder analyzerProvider = new TestModuleProvider();
            ModuleServiceHolder telemetryProvider = new TestModuleProvider();

            moduleManager.register(CoreModule.NAME, coreProvider);
            moduleManager.register(StorageModule.NAME, storageProvider);
            moduleManager.register(AnalyzerModule.NAME, analyzerProvider);
            moduleManager.register(TelemetryModule.NAME, telemetryProvider);

            coreProvider.registerServiceImplementation(SourceReceiver.class, receiver);
            coreProvider.registerServiceImplementation(NamingControl.class,
                                                       new NamingControl(512, 512, 512, new EndpointNameGrouping()));
            coreProvider.registerServiceImplementation(ConfigService.class, searchableConfigService());
            coreProvider.registerServiceImplementation(ModelRegistry.class, new ModelRegistry() {
                @Override
                public Model add(Class<?> aClass, int scopeId, Storage storage, StorageManipulationOpt opt) {
                    return Mockito.mock(Model.class);
                }

                @Override
                public List<Model> remove(Class<?> streamClass, StorageManipulationOpt opt) {
                    return List.of();
                }

                @Override
                public void addModelListener(CreatingListener listener) {
                }
            });

            storageProvider.registerServiceImplementation(StorageBuilderFactory.class, new StorageBuilderFactory.Default());
            storageProvider.registerServiceImplementation(StorageDAO.class, new EmbeddedStorageDAO(storage));
            storageProvider.registerServiceImplementation(IBatchDAO.class, storage);

            telemetryProvider.registerServiceImplementation(MetricsCreator.class, new MetricsCreator() {
                @Override
                public CounterMetrics createCounter(String name,
                                                    String tips,
                                                    MetricsTag.Keys tagKeys,
                                                    MetricsTag.Values tagValues) {
                    return new CounterMetrics() {
                        @Override
                        public void inc() {
                        }

                        @Override
                        public void inc(double value) {
                        }
                    };
                }

                @Override
                public org.apache.skywalking.oap.server.telemetry.api.GaugeMetrics createGauge(String name,
                                                                                               String tips,
                                                                                               MetricsTag.Keys tagKeys,
                                                                                               MetricsTag.Values tagValues) {
                    return null;
                }

                @Override
                public HistogramMetrics createHistogramMetric(String name,
                                                              String tips,
                                                              MetricsTag.Keys tagKeys,
                                                              MetricsTag.Values tagValues,
                                                              double... buckets) {
                    return new HistogramMetrics() {
                        @Override
                        public void observe(double value) {
                        }
                    };
                }
            });

            AnalyzerModuleConfig analyzerConfig = new AnalyzerModuleConfig();
            TraceSamplingPolicyWatcher samplingPolicyWatcher = Mockito.mock(TraceSamplingPolicyWatcher.class);
            when(samplingPolicyWatcher.shouldSample(anyString(), anyInt(), anyInt())).thenReturn(true);
            analyzerConfig.setTraceSamplingPolicyWatcher(samplingPolicyWatcher);

            SegmentParserServiceImpl parserService = new SegmentParserServiceImpl(moduleManager, analyzerConfig);
            SegmentParserListenerManager listenerManager = new SegmentParserListenerManager();
            listenerManager.add(new SegmentAnalysisListener.Factory(moduleManager, analyzerConfig));
            parserService.setListenerManager(listenerManager);

            this.queue = new QueuedSegmentParserService(parserService, QUEUE_CONSUMER_COUNT, expectedSegments);
            analyzerProvider.registerServiceImplementation(ISegmentParserService.class, queue);

            RecordStreamProcessor processor = RecordStreamProcessor.getInstance();
            processor.setRecordDataTTL(1);
            processor.create(moduleManager, SegmentRecord.class.getAnnotation(Stream.class), SegmentRecord.class);

            this.handler = new TraceSegmentReportServiceHandler(moduleManager);
        }

        @Override
        public void close() throws Exception {
            queue.close();
            resetRecordWorkers();
        }

        private ConfigService searchableConfigService() {
            ConfigService configService = Mockito.mock(ConfigService.class);
            SearchableTracesTagsWatcher watcher = Mockito.mock(SearchableTracesTagsWatcher.class);
            when(watcher.getSearchableTags()).thenReturn(Set.of("tenant", "region"));
            when(configService.getSearchableTracesTags()).thenReturn(watcher);
            return configService;
        }
    }

    private static final class QueuedSegmentParserService implements ISegmentParserService, AutoCloseable {
        private final ISegmentParserService delegate;
        private final BlockingQueue<SegmentObject> queue = new LinkedBlockingQueue<>();
        private final ExecutorService consumers;
        private final CountDownLatch processedLatch;
        private final AtomicInteger enqueuedCount = new AtomicInteger();
        private final AtomicInteger consumedCount = new AtomicInteger();
        private final AtomicBoolean closed = new AtomicBoolean(false);

        private QueuedSegmentParserService(ISegmentParserService delegate, int consumerCount, int expectedSegments) {
            this.delegate = delegate;
            this.processedLatch = new CountDownLatch(expectedSegments);
            this.consumers = Executors.newFixedThreadPool(consumerCount);
            for (int i = 0; i < consumerCount; i++) {
                consumers.execute(() -> {
                    while (!closed.get() || !queue.isEmpty()) {
                        try {
                            SegmentObject segment = queue.poll(100, TimeUnit.MILLISECONDS);
                            if (segment == null) {
                                continue;
                            }
                            delegate.send(segment);
                            consumedCount.incrementAndGet();
                            processedLatch.countDown();
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            return;
                        }
                    }
                });
            }
        }

        @Override
        public void send(SegmentObject segment) {
            if (closed.get()) {
                throw new IllegalStateException("queue is closed");
            }
            enqueuedCount.incrementAndGet();
            queue.add(segment);
        }

        private int enqueuedCount() {
            return enqueuedCount.get();
        }

        private int consumedCount() {
            return consumedCount.get();
        }

        private boolean awaitProcessed(Duration timeout) throws InterruptedException {
            return processedLatch.await(timeout.toMillis(), TimeUnit.MILLISECONDS);
        }

        @Override
        public void close() throws Exception {
            closed.set(true);
            consumers.shutdown();
            consumers.awaitTermination(AWAIT_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        }
    }

    private static final class DispatchingSourceReceiver implements SourceReceiver {
        private final AtomicInteger segmentCount = new AtomicInteger();
        private final SegmentDispatcher segmentDispatcher = new SegmentDispatcher();

        @Override
        public void receive(ISource source) {
            if (source instanceof Segment) {
                segmentCount.incrementAndGet();
                segmentDispatcher.dispatch((Segment) source);
            }
        }

        @Override
        public DispatcherDetectorListener getDispatcherDetectorListener() {
            return null;
        }

        private int segmentCount() {
            return segmentCount.get();
        }
    }

    private static final class EmbeddedStorageDAO implements StorageDAO {
        private final EmbeddedSegmentStorage storage;

        private EmbeddedStorageDAO(EmbeddedSegmentStorage storage) {
            this.storage = storage;
        }

        @Override
        public IMetricsDAO newMetricsDao(StorageBuilder storageBuilder) {
            throw unsupported();
        }

        @Override
        public IRecordDAO newRecordDao(StorageBuilder storageBuilder) {
            return new EmbeddedRecordDAO(storage);
        }

        @Override
        public INoneStreamDAO newNoneStreamDao(StorageBuilder storageBuilder) {
            throw unsupported();
        }

        @Override
        public IManagementDAO newManagementDao(StorageBuilder storageBuilder) {
            throw unsupported();
        }

        private UnsupportedOperationException unsupported() {
            return new UnsupportedOperationException();
        }
    }

    private static final class EmbeddedRecordDAO implements IRecordDAO {
        private final EmbeddedSegmentStorage storage;

        private EmbeddedRecordDAO(EmbeddedSegmentStorage storage) {
            this.storage = storage;
        }

        @Override
        public InsertRequest prepareBatchInsert(Model model, Record record) {
            return new SegmentInsertRequest(storage, copyOf((SegmentRecord) record));
        }
    }

    private static final class EmbeddedSegmentStorage implements IBatchDAO {
        private final Map<String, SegmentRecord> storedRecords = new ConcurrentHashMap<>();
        private final AtomicInteger insertCount = new AtomicInteger();

        @Override
        public void insert(InsertRequest insertRequest) {
            SegmentInsertRequest request = (SegmentInsertRequest) insertRequest;
            storedRecords.put(request.record.getSegmentId(), request.record);
            insertCount.incrementAndGet();
            insertRequest.onInsertCompleted();
        }

        @Override
        public CompletableFuture<Void> flush(List<PrepareRequest> prepareRequests) {
            for (PrepareRequest prepareRequest : prepareRequests) {
                if (prepareRequest instanceof SegmentInsertRequest) {
                    insert((SegmentInsertRequest) prepareRequest);
                }
            }
            return CompletableFuture.completedFuture(null);
        }

        private Map<String, SegmentRecord> snapshot() {
            return new HashMap<>(storedRecords);
        }

        private int insertCount() {
            return insertCount.get();
        }
    }

    private static final class SegmentInsertRequest implements InsertRequest {
        private final EmbeddedSegmentStorage storage;
        private final SegmentRecord record;

        private SegmentInsertRequest(EmbeddedSegmentStorage storage, SegmentRecord record) {
            this.storage = storage;
            this.record = record;
        }

        @Override
        public void onInsertCompleted() {
        }
    }

    private static SegmentRecord copyOf(SegmentRecord source) {
        SegmentRecord copy = new SegmentRecord();
        copy.setSegmentId(source.getSegmentId());
        copy.setTraceId(source.getTraceId());
        copy.setServiceId(source.getServiceId());
        copy.setServiceInstanceId(source.getServiceInstanceId());
        copy.setEndpointId(source.getEndpointId());
        copy.setStartTime(source.getStartTime());
        copy.setLatency(source.getLatency());
        copy.setIsError(source.getIsError());
        copy.setTimeBucket(source.getTimeBucket());
        copy.setDataBinary(Arrays.copyOf(source.getDataBinary(), source.getDataBinary().length));
        copy.setTags(source.getTags() == null ? null : new ArrayList<>(source.getTags()));
        return copy;
    }

    private static final class TestModuleManager extends ModuleManager {
        private final Map<String, ModuleProviderHolder> modules = new ConcurrentHashMap<>();

        private TestModuleManager() {
            super("trace-segment-concurrency-test");
        }

        private void register(String name, ModuleServiceHolder provider) {
            modules.put(name, () -> provider);
        }

        @Override
        public boolean has(String moduleName) {
            return modules.containsKey(moduleName);
        }

        @Override
        public ModuleProviderHolder find(String moduleName) throws ModuleNotFoundRuntimeException {
            ModuleProviderHolder provider = modules.get(moduleName);
            if (provider == null) {
                throw new ModuleNotFoundRuntimeException(moduleName + " missing.");
            }
            return provider;
        }
    }

    private static final class TestModuleProvider implements ModuleServiceHolder {
        private final Map<Class<? extends Service>, Service> services = new ConcurrentHashMap<>();

        @Override
        public void registerServiceImplementation(Class<? extends Service> serviceType, Service service) {
            services.put(serviceType, service);
        }

        @Override
        public <T extends Service> T getService(Class<T> serviceType) {
            return serviceType.cast(services.get(serviceType));
        }
    }

    private static final class NoopCommandsObserver implements StreamObserver<Commands> {
        private static final NoopCommandsObserver INSTANCE = new NoopCommandsObserver();

        @Override
        public void onNext(Commands value) {
        }

        @Override
        public void onError(Throwable t) {
        }

        @Override
        public void onCompleted() {
        }
    }
}
