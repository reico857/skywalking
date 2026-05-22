package org.apache.skywalking.oap.server.core.trace;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import static org.assertj.core.api.Assertions.assertThat;

public class TraceSegmentAdvancedConcurrentTest {

    private static final int LARGE_SEGMENT_COUNT = 2000;
    private static final int TRACES_COUNT = 200;
    private static final int SEGMENTS_PER_TRACE = 10;
    private static final int CONSUMER_THREADS = 8;
    private static final int PRODUCER_THREADS = 16;

    private TraceSegmentQueue queue;
    private MockTraceStorage storage;
    private TraceSegmentConsumer consumer;
    private ExecutorService producerExecutor;

    @BeforeEach
    public void setUp() {
        queue = new TraceSegmentQueue(5000);
        storage = new MockTraceStorage();
        consumer = new TraceSegmentConsumer(queue, storage, CONSUMER_THREADS);
        producerExecutor = Executors.newFixedThreadPool(PRODUCER_THREADS);
    }

    @AfterEach
    public void tearDown() {
        if (consumer != null) {
            consumer.stop();
        }
        if (producerExecutor != null) {
            producerExecutor.shutdownNow();
        }
    }

    @Test
    @Timeout(value = 120, unit = TimeUnit.SECONDS)
    public void testHighVolumeConcurrentWriting() throws InterruptedException {
        List<TraceSegment> testSegments = TraceTestDataGenerator.generateMultipleTraces(
            TRACES_COUNT, SEGMENTS_PER_TRACE
        );
        Map<String, Integer> expectedSegmentsMap = TraceTestDataGenerator.buildTraceExpectedSegmentsMap(testSegments);
        
        consumer.start();
        
        CountDownLatch produceLatch = new CountDownLatch(PRODUCER_THREADS);
        AtomicInteger producedCount = new AtomicInteger(0);
        
        int segmentsPerProducer = testSegments.size() / PRODUCER_THREADS;
        for (int i = 0; i < PRODUCER_THREADS; i++) {
            final int startIndex = i * segmentsPerProducer;
            final int endIndex = (i == PRODUCER_THREADS - 1) ? testSegments.size() : (i + 1) * segmentsPerProducer;
            
            producerExecutor.submit(() -> {
                try {
                    for (int j = startIndex; j < endIndex; j++) {
                        TraceSegment segment = testSegments.get(j);
                        queue.offer(segment);
                        producedCount.incrementAndGet();
                    }
                } finally {
                    produceLatch.countDown();
                }
            });
        }
        
        produceLatch.await(60, TimeUnit.SECONDS);
        Thread.sleep(5000);
        consumer.stop();
        
        TraceConsistencyValidator.validateNoDataLoss(testSegments.size(), storage);
        TraceConsistencyValidator.validateAllTraceCompleteness(expectedSegmentsMap, storage);
    }

    @Test
    @Timeout(value = 90, unit = TimeUnit.SECONDS)
    public void testLargeSegmentWithManySpans() throws InterruptedException {
        List<TraceSegment> testSegments = TraceTestDataGenerator.generateLargeSegmentWithManySpans(100);
        TraceSegment largeSegment = testSegments.get(0);
        
        consumer.start();
        
        CountDownLatch produceLatch = new CountDownLatch(1);
        producerExecutor.submit(() -> {
            try {
                queue.offer(largeSegment);
            } finally {
                produceLatch.countDown();
            }
        });
        
        produceLatch.await(30, TimeUnit.SECONDS);
        Thread.sleep(2000);
        consumer.stop();
        
        List<TraceSegment> storedSegments = storage.getTraceSegmentsByTraceId(largeSegment.getTraceId());
        assertThat(storedSegments).hasSize(1);
        
        TraceSegment storedSegment = storedSegments.get(0);
        TraceConsistencyValidator.validateSpanIntegrity(largeSegment, storedSegment);
        TraceConsistencyValidator.validateSpanOrder(storedSegment);
    }

    @Test
    @Timeout(value = 90, unit = TimeUnit.SECONDS)
    public void testNestedTraceStructure() throws InterruptedException {
        List<TraceSegment> testSegments = TraceTestDataGenerator.generateNestedTraceStructure();
        String traceId = testSegments.get(0).getTraceId();
        
        consumer.start();
        
        CountDownLatch produceLatch = new CountDownLatch(1);
        producerExecutor.submit(() -> {
            try {
                for (TraceSegment segment : testSegments) {
                    queue.offer(segment);
                }
            } finally {
                produceLatch.countDown();
            }
        });
        
        produceLatch.await(30, TimeUnit.SECONDS);
        Thread.sleep(2000);
        consumer.stop();
        
        List<TraceSegment> storedSegments = storage.getTraceSegmentsByTraceId(traceId);
        assertThat(storedSegments).hasSize(testSegments.size());
        
        for (TraceSegment original : testSegments) {
            TraceSegment found = storedSegments.stream()
                .filter(s -> s.getSegmentId().equals(original.getSegmentId()))
                .findFirst()
                .orElse(null);
            
            assertThat(found).isNotNull();
            TraceConsistencyValidator.validateSpanIntegrity(original, found);
        }
    }

    @Test
    @Timeout(value = 120, unit = TimeUnit.SECONDS)
    public void testBurstyTrafficPattern() throws InterruptedException {
        List<TraceSegment> testSegments = TraceTestDataGenerator.generateMultipleTraces(
            TRACES_COUNT, SEGMENTS_PER_TRACE
        );
        
        consumer.start();
        
        AtomicInteger producedCount = new AtomicInteger(0);
        
        // Simulate bursty traffic - multiple waves of production
        int waveCount = 5;
        int segmentsPerWave = testSegments.size() / waveCount;
        
        for (int wave = 0; wave < waveCount; wave++) {
            final int waveStart = wave * segmentsPerWave;
            final int waveEnd = (wave == waveCount - 1) ? testSegments.size() : (wave + 1) * segmentsPerWave;
            
            CountDownLatch waveLatch = new CountDownLatch(1);
            
            producerExecutor.submit(() -> {
                try {
                    for (int i = waveStart; i < waveEnd; i++) {
                        TraceSegment segment = testSegments.get(i);
                        queue.offer(segment);
                        producedCount.incrementAndGet();
                    }
                } finally {
                    waveLatch.countDown();
                }
            });
            
            waveLatch.await(30, TimeUnit.SECONDS);
            Thread.sleep(500); // Short pause between bursts
        }
        
        Thread.sleep(5000);
        consumer.stop();
        
        TraceConsistencyValidator.validateNoDataLoss(testSegments.size(), storage);
    }
}
