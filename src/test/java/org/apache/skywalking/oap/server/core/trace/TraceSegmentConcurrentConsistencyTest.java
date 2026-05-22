package org.apache.skywalking.oap.server.core.trace;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import static org.assertj.core.api.Assertions.assertThat;

public class TraceSegmentConcurrentConsistencyTest {

    private static final int TOTAL_SEGMENTS = 1000;
    private static final int TRACES_COUNT = 100;
    private static final int SEGMENTS_PER_TRACE = 10;
    private static final int CONSUMER_THREADS = 4;
    private static final int PRODUCER_THREADS = 8;

    private TraceSegmentQueue queue;
    private MockTraceStorage storage;
    private TraceSegmentConsumer consumer;
    private ExecutorService producerExecutor;

    @BeforeEach
    public void setUp() {
        queue = new TraceSegmentQueue(2000);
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
        if (queue != null) {
            queue.stop();
        }
    }

    @Test
    @Timeout(value = 60, unit = TimeUnit.SECONDS)
    public void testConcurrentSegmentWriting_NoDataLoss() throws InterruptedException {
        // Generate test data
        List<TraceSegment> testSegments = generateTestSegments();
        
        // Start consumer
        consumer.start();
        
        // Produce segments concurrently
        CountDownLatch produceLatch = new CountDownLatch(PRODUCER_THREADS);
        AtomicInteger producedCount = new AtomicInteger(0);
        
        int segmentsPerProducer = TOTAL_SEGMENTS / PRODUCER_THREADS;
        for (int i = 0; i < PRODUCER_THREADS; i++) {
            final int startIndex = i * segmentsPerProducer;
            final int endIndex = (i == PRODUCER_THREADS - 1) ? TOTAL_SEGMENTS : (i + 1) * segmentsPerProducer;
            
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
        
        // Wait for all producers to finish
        produceLatch.await(30, TimeUnit.SECONDS);
        
        // Wait for consumer to process all segments
        Thread.sleep(3000);
        
        // Stop consumer
        consumer.stop();
        
        // Verify no data loss
        assertThat(producedCount.get()).isEqualTo(TOTAL_SEGMENTS);
        assertThat(storage.getTotalWriteCount()).isEqualTo(TOTAL_SEGMENTS);
        assertThat(storage.getErrorCount()).isEqualTo(0);
        
        // Verify all traces are complete
        verifyTraceCompleteness(testSegments);
    }

    @Test
    @Timeout(value = 60, unit = TimeUnit.SECONDS)
    public void testSpanOrderConsistency() throws InterruptedException {
        // Generate test data with ordered spans
        List<TraceSegment> testSegments = generateTestSegmentsWithOrderedSpans();
        
        consumer.start();
        
        // Produce segments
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
        
        // Verify span order within each segment
        for (TraceSegment originalSegment : testSegments) {
            List<TraceSegment> storedSegments = storage.getTraceSegmentsByTraceId(originalSegment.getTraceId());
            assertThat(storedSegments).isNotEmpty();
            
            TraceSegment storedSegment = findSegmentById(storedSegments, originalSegment.getSegmentId());
            assertThat(storedSegment).isNotNull();
            
            verifySpanOrder(originalSegment.getSpans(), storedSegment.getSpans());
        }
    }

    @Test
    @Timeout(value = 60, unit = TimeUnit.SECONDS)
    public void testQueueUnderHighPressure() throws InterruptedException {
        int extraSegments = 500;
        List<TraceSegment> testSegments = generateTestSegments();
        
        // Create a smaller queue to test pressure
        TraceSegmentQueue smallQueue = new TraceSegmentQueue(100);
        MockTraceStorage pressureStorage = new MockTraceStorage();
        TraceSegmentConsumer pressureConsumer = new TraceSegmentConsumer(smallQueue, pressureStorage, CONSUMER_THREADS);
        
        pressureConsumer.start();
        
        // Produce segments faster than consumer can process
        CountDownLatch produceLatch = new CountDownLatch(1);
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger failCount = new AtomicInteger(0);
        
        producerExecutor.submit(() -> {
            try {
                for (TraceSegment segment : testSegments) {
                    if (smallQueue.offer(segment)) {
                        successCount.incrementAndGet();
                    } else {
                        failCount.incrementAndGet();
                    }
                }
            } finally {
                produceLatch.countDown();
            }
        });
        
        produceLatch.await(30, TimeUnit.SECONDS);
        Thread.sleep(5000);
        pressureConsumer.stop();
        
        // Verify system handles pressure properly
        assertThat(successCount.get()).isGreaterThan(0);
    }

    private List<TraceSegment> generateTestSegments() {
        List<TraceSegment> segments = new ArrayList<>();
        
        for (int traceIndex = 0; traceIndex < TRACES_COUNT; traceIndex++) {
            String traceId = "trace-" + traceIndex;
            
            for (int segmentIndex = 0; segmentIndex < SEGMENTS_PER_TRACE; segmentIndex++) {
                String segmentId = traceId + "-segment-" + segmentIndex;
                TraceSegment segment = new TraceSegment(
                    traceId,
                    segmentId,
                    "service-" + (traceIndex % 5),
                    "instance-" + (traceIndex % 3)
                );
                segment.setStartTime(System.currentTimeMillis() - 10000);
                segment.setEndTime(System.currentTimeMillis());
                
                // Add spans
                for (int spanIndex = 0; spanIndex < 5; spanIndex++) {
                    Span span = new Span(
                        "span-" + spanIndex,
                        spanIndex == 0 ? null : "span-" + (spanIndex - 1),
                        "operation-" + spanIndex,
                        System.currentTimeMillis() - 5000 + spanIndex * 100,
                        System.currentTimeMillis() - 5000 + spanIndex * 100 + 50
                    );
                    span.addTag("key" + spanIndex + "=value" + spanIndex);
                    segment.addSpan(span);
                }
                
                segments.add(segment);
            }
        }
        
        return segments;
    }

    private List<TraceSegment> generateTestSegmentsWithOrderedSpans() {
        List<TraceSegment> segments = new ArrayList<>();
        
        for (int i = 0; i < 50; i++) {
            String traceId = "ordered-trace-" + i;
            String segmentId = traceId + "-segment-0";
            TraceSegment segment = new TraceSegment(traceId, segmentId, "service-test", "instance-test");
            
            // Add spans with explicit order
            for (int spanIndex = 0; spanIndex < 10; spanIndex++) {
                Span span = new Span(
                    String.valueOf(spanIndex),
                    spanIndex == 0 ? null : String.valueOf(spanIndex - 1),
                    "op-" + spanIndex,
                    spanIndex * 100,
                    spanIndex * 100 + 50
                );
                segment.addSpan(span);
            }
            
            segments.add(segment);
        }
        
        return segments;
    }

    private void verifyTraceCompleteness(List<TraceSegment> originalSegments) {
        for (int traceIndex = 0; traceIndex < TRACES_COUNT; traceIndex++) {
            String traceId = "trace-" + traceIndex;
            List<TraceSegment> storedSegments = storage.getTraceSegmentsByTraceId(traceId);
            
            // Verify we have all segments for this trace
            assertThat(storedSegments.size()).isEqualTo(SEGMENTS_PER_TRACE);
            
            // Verify all segment IDs are present
            for (int segmentIndex = 0; segmentIndex < SEGMENTS_PER_TRACE; segmentIndex++) {
                String expectedSegmentId = traceId + "-segment-" + segmentIndex;
                boolean found = storedSegments.stream()
                    .anyMatch(s -> s.getSegmentId().equals(expectedSegmentId));
                assertThat(found).isTrue();
            }
        }
    }

    private TraceSegment findSegmentById(List<TraceSegment> segments, String segmentId) {
        return segments.stream()
            .filter(s -> s.getSegmentId().equals(segmentId))
            .findFirst()
            .orElse(null);
    }

    private void verifySpanOrder(List<Span> originalSpans, List<Span> storedSpans) {
        assertThat(storedSpans.size()).isEqualTo(originalSpans.size());
        
        for (int i = 0; i < originalSpans.size(); i++) {
            Span originalSpan = originalSpans.get(i);
            Span storedSpan = storedSpans.get(i);
            
            assertThat(storedSpan.getSpanId()).isEqualTo(originalSpan.getSpanId());
            assertThat(storedSpan.getParentSpanId()).isEqualTo(originalSpan.getParentSpanId());
            assertThat(storedSpan.getOperationName()).isEqualTo(originalSpan.getOperationName());
            assertThat(storedSpan.getStartTime()).isEqualTo(originalSpan.getStartTime());
            assertThat(storedSpan.getEndTime()).isEqualTo(originalSpan.getEndTime());
        }
    }
}
