package org.apache.skywalking.oap.server.core.trace;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public class TraceSegmentConsumer {
    private final TraceSegmentQueue queue;
    private final MockTraceStorage storage;
    private final ExecutorService executorService;
    private final AtomicInteger processedCount;
    private volatile boolean isRunning;

    public TraceSegmentConsumer(TraceSegmentQueue queue, MockTraceStorage storage, int threadCount) {
        this.queue = queue;
        this.storage = storage;
        this.executorService = Executors.newFixedThreadPool(threadCount);
        this.processedCount = new AtomicInteger(0);
        this.isRunning = true;
    }

    public void start() {
        for (int i = 0; i < executorService.getMaximumPoolSize(); i++) {
            executorService.submit(this::consumeLoop);
        }
    }

    private void consumeLoop() {
        while (isRunning || !queue.isEmpty()) {
            try {
                TraceSegment segment = queue.take();
                if (segment != null) {
                    storage.write(segment);
                    processedCount.incrementAndGet();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                // Log error but continue processing
                e.printStackTrace();
            }
        }
    }

    public void stop() {
        this.isRunning = false;
        executorService.shutdown();
        try {
            if (!executorService.awaitTermination(30, TimeUnit.SECONDS)) {
                executorService.shutdownNow();
            }
        } catch (InterruptedException e) {
            executorService.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    public int getProcessedCount() {
        return processedCount.get();
    }

    public boolean isRunning() {
        return isRunning;
    }
}
