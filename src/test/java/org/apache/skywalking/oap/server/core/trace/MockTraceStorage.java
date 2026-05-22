package org.apache.skywalking.oap.server.core.trace;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

public class MockTraceStorage {
    private final Map<String, List<TraceSegment>> traceSegmentsByTraceId;
    private final AtomicInteger writeCount;
    private final AtomicInteger errorCount;

    public MockTraceStorage() {
        this.traceSegmentsByTraceId = new ConcurrentHashMap<>();
        this.writeCount = new AtomicInteger(0);
        this.errorCount = new AtomicInteger(0);
    }

    public void write(TraceSegment segment) {
        try {
            String traceId = segment.getTraceId();
            traceSegmentsByTraceId.computeIfAbsent(traceId, k -> new ArrayList<>());
            synchronized (traceSegmentsByTraceId.get(traceId)) {
                traceSegmentsByTraceId.get(traceId).add(segment);
            }
            writeCount.incrementAndGet();
        } catch (Exception e) {
            errorCount.incrementAndGet();
            throw e;
        }
    }

    public List<TraceSegment> getTraceSegmentsByTraceId(String traceId) {
        List<TraceSegment> segments = traceSegmentsByTraceId.get(traceId);
        return segments != null ? new ArrayList<>(segments) : new ArrayList<>();
    }

    public int getTotalWriteCount() {
        return writeCount.get();
    }

    public int getErrorCount() {
        return errorCount.get();
    }

    public int getUniqueTraceCount() {
        return traceSegmentsByTraceId.size();
    }

    public void clear() {
        traceSegmentsByTraceId.clear();
        writeCount.set(0);
        errorCount.set(0);
    }

    public Map<String, List<TraceSegment>> getAllTraceSegments() {
        return new HashMap<>(traceSegmentsByTraceId);
    }
}
