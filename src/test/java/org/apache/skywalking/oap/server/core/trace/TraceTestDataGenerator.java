package org.apache.skywalking.oap.server.core.trace;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class TraceTestDataGenerator {

    public static List<TraceSegment> generateMultipleTraces(int traceCount, int segmentsPerTrace) {
        List<TraceSegment> allSegments = new ArrayList<>();
        
        for (int i = 0; i < traceCount; i++) {
            String traceId = UUID.randomUUID().toString();
            allSegments.addAll(generateSingleTrace(traceId, segmentsPerTrace, i));
        }
        
        return allSegments;
    }

    public static List<TraceSegment> generateSingleTrace(String traceId, int segmentCount, int traceIndex) {
        List<TraceSegment> segments = new ArrayList<>();
        long baseTime = System.currentTimeMillis() - 10000;
        
        for (int i = 0; i < segmentCount; i++) {
            TraceSegment segment = new TraceSegment(
                traceId,
                traceId + "-segment-" + i,
                "service-" + (traceIndex % 10),
                "instance-" + (traceIndex % 5)
            );
            
            segment.setStartTime(baseTime + i * 1000);
            segment.setEndTime(baseTime + i * 1000 + 500);
            
            // Add spans to the segment
            int spanCount = 3 + (i % 5); // Vary span count
            for (int j = 0; j < spanCount; j++) {
                Span span = new Span(
                    "span-" + j,
                    j == 0 ? null : "span-" + (j - 1),
                    "operation-" + j,
                    baseTime + i * 1000 + j * 100,
                    baseTime + i * 1000 + j * 100 + 80
                );
                span.addTag("service=" + segment.getServiceName());
                span.addTag("instance=" + segment.getServiceInstanceId());
                segment.addSpan(span);
            }
            
            segments.add(segment);
        }
        
        return segments;
    }

    public static Map<String, Integer> buildTraceExpectedSegmentsMap(List<TraceSegment> segments) {
        Map<String, Integer> result = new HashMap<>();
        
        for (TraceSegment segment : segments) {
            String traceId = segment.getTraceId();
            result.put(traceId, result.getOrDefault(traceId, 0) + 1);
        }
        
        return result;
    }

    public static List<TraceSegment> generateLargeSegmentWithManySpans(int spanCount) {
        List<TraceSegment> segments = new ArrayList<>();
        String traceId = UUID.randomUUID().toString();
        String segmentId = traceId + "-segment-0";
        
        TraceSegment segment = new TraceSegment(traceId, segmentId, "large-service", "instance-1");
        long baseTime = System.currentTimeMillis();
        
        for (int i = 0; i < spanCount; i++) {
            Span span = new Span(
                String.valueOf(i),
                i == 0 ? null : String.valueOf(i - 1),
                "operation-" + i,
                baseTime + i * 10,
                baseTime + i * 10 + 5
            );
            segment.addSpan(span);
        }
        
        segments.add(segment);
        return segments;
    }

    public static List<TraceSegment> generateNestedTraceStructure() {
        List<TraceSegment> segments = new ArrayList<>();
        String traceId = UUID.randomUUID().toString();
        
        // Root segment
        TraceSegment rootSegment = new TraceSegment(
            traceId, traceId + "-segment-0", "gateway-service", "gateway-1"
        );
        Span rootSpan = new Span("0", null, "/api/entry", 1000, 2000);
        rootSegment.addSpan(rootSpan);
        segments.add(rootSegment);
        
        // Middle segments
        for (int i = 1; i <= 3; i++) {
            TraceSegment middleSegment = new TraceSegment(
                traceId, traceId + "-segment-" + i, "service-" + i, "instance-" + i
            );
            
            for (int j = 0; j < 3; j++) {
                Span span = new Span(
                    String.valueOf(j),
                    j == 0 ? "0" : String.valueOf(j - 1),
                    "op-" + j,
                    1100 + j * 200,
                    1100 + j * 200 + 150
                );
                middleSegment.addSpan(span);
            }
            
            segments.add(middleSegment);
        }
        
        return segments;
    }
}
