package org.apache.skywalking.oap.server.core.trace;

import java.util.*;
import java.util.stream.Collectors;
import static org.assertj.core.api.Assertions.assertThat;

public class TraceConsistencyValidator {

    public static void validateNoDataLoss(int expectedCount, MockTraceStorage storage) {
        assertThat(storage.getTotalWriteCount())
            .as("All segments should be written to storage")
            .isEqualTo(expectedCount);
        
        assertThat(storage.getErrorCount())
            .as("No write errors should occur")
            .isEqualTo(0);
    }

    public static void validateTraceCompleteness(String traceId, int expectedSegments, MockTraceStorage storage) {
        List<TraceSegment> segments = storage.getTraceSegmentsByTraceId(traceId);
        
        assertThat(segments.size())
            .as("Trace " + traceId + " should have all segments")
            .isEqualTo(expectedSegments);
        
        // Verify no duplicate segments
        Set<String> segmentIds = segments.stream()
            .map(TraceSegment::getSegmentId)
            .collect(Collectors.toSet());
        
        assertThat(segmentIds.size())
            .as("No duplicate segments in trace " + traceId)
            .isEqualTo(expectedSegments);
    }

    public static void validateSpanOrder(TraceSegment segment) {
        List<Span> spans = segment.getSpans();
        
        if (spans.size() <= 1) {
            return;
        }
        
        // Check that span IDs form a valid chain
        Map<String, Span> spanById = spans.stream()
            .collect(Collectors.toMap(Span::getSpanId, s -> s));
        
        for (Span span : spans) {
            if (span.getParentSpanId() != null) {
                assertThat(spanById.containsKey(span.getParentSpanId()))
                    .as("Parent span " + span.getParentSpanId() + " should exist for span " + span.getSpanId())
                    .isTrue();
            }
        }
        
        // Check timestamp order
        long previousEndTime = -1;
        for (Span span : spans) {
            if (previousEndTime > 0) {
                assertThat(span.getStartTime())
                    .as("Span start time should be after previous span end time")
                    .isGreaterThanOrEqualTo(previousEndTime);
            }
            assertThat(span.getEndTime())
                .as("Span end time should be after start time")
                .isGreaterThanOrEqualTo(span.getStartTime());
            previousEndTime = span.getEndTime();
        }
    }

    public static void validateAllTraceCompleteness(
            Map<String, Integer> traceExpectedSegments, 
            MockTraceStorage storage) {
        
        for (Map.Entry<String, Integer> entry : traceExpectedSegments.entrySet()) {
            validateTraceCompleteness(entry.getKey(), entry.getValue(), storage);
        }
    }

    public static void validateSpanIntegrity(TraceSegment original, TraceSegment stored) {
        assertThat(stored.getTraceId()).isEqualTo(original.getTraceId());
        assertThat(stored.getSegmentId()).isEqualTo(original.getSegmentId());
        assertThat(stored.getServiceName()).isEqualTo(original.getServiceName());
        assertThat(stored.getServiceInstanceId()).isEqualTo(original.getServiceInstanceId());
        assertThat(stored.getSpans().size()).isEqualTo(original.getSpans().size());
        
        for (int i = 0; i < original.getSpans().size(); i++) {
            Span originalSpan = original.getSpans().get(i);
            Span storedSpan = stored.getSpans().get(i);
            
            assertThat(storedSpan.getSpanId()).isEqualTo(originalSpan.getSpanId());
            assertThat(storedSpan.getParentSpanId()).isEqualTo(originalSpan.getParentSpanId());
            assertThat(storedSpan.getOperationName()).isEqualTo(originalSpan.getOperationName());
            assertThat(storedSpan.getStartTime()).isEqualTo(originalSpan.getStartTime());
            assertThat(storedSpan.getEndTime()).isEqualTo(originalSpan.getEndTime());
            assertThat(storedSpan.getTags()).containsAll(originalSpan.getTags());
        }
    }

    public static Map<String, List<String>> collectTraceSegmentIds(MockTraceStorage storage) {
        Map<String, List<String>> result = new HashMap<>();
        
        for (Map.Entry<String, List<TraceSegment>> entry : storage.getAllTraceSegments().entrySet()) {
            List<String> segmentIds = entry.getValue().stream()
                .map(TraceSegment::getSegmentId)
                .sorted()
                .collect(Collectors.toList());
            result.put(entry.getKey(), segmentIds);
        }
        
        return result;
    }
}
