package org.apache.skywalking.oap.server.core.trace;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;

public class TraceSegmentQueue {
    private final BlockingQueue<TraceSegment> queue;
    private volatile boolean isRunning;

    public TraceSegmentQueue(int capacity) {
        this.queue = new ArrayBlockingQueue<>(capacity);
        this.isRunning = true;
    }

    public boolean offer(TraceSegment segment) {
        if (!isRunning) {
            return false;
        }
        return queue.offer(segment);
    }

    public TraceSegment take() throws InterruptedException {
        return queue.take();
    }

    public TraceSegment poll() {
        return queue.poll();
    }

    public int size() {
        return queue.size();
    }

    public boolean isEmpty() {
        return queue.isEmpty();
    }

    public void stop() {
        this.isRunning = false;
    }

    public boolean isRunning() {
        return isRunning;
    }

    public void clear() {
        queue.clear();
    }
}
