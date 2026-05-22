package org.apache.skywalking.oap.server.core.trace;

import java.util.ArrayList;
import java.util.List;

public class TraceSegment {
    private String traceId;
    private String segmentId;
    private String serviceName;
    private String serviceInstanceId;
    private long startTime;
    private long endTime;
    private List<Span> spans;
    private boolean isError;

    public TraceSegment() {
        this.spans = new ArrayList<>();
        this.isError = false;
    }

    public TraceSegment(String traceId, String segmentId, String serviceName, String serviceInstanceId) {
        this.traceId = traceId;
        this.segmentId = segmentId;
        this.serviceName = serviceName;
        this.serviceInstanceId = serviceInstanceId;
        this.spans = new ArrayList<>();
        this.isError = false;
    }

    public String getTraceId() {
        return traceId;
    }

    public void setTraceId(String traceId) {
        this.traceId = traceId;
    }

    public String getSegmentId() {
        return segmentId;
    }

    public void setSegmentId(String segmentId) {
        this.segmentId = segmentId;
    }

    public String getServiceName() {
        return serviceName;
    }

    public void setServiceName(String serviceName) {
        this.serviceName = serviceName;
    }

    public String getServiceInstanceId() {
        return serviceInstanceId;
    }

    public void setServiceInstanceId(String serviceInstanceId) {
        this.serviceInstanceId = serviceInstanceId;
    }

    public long getStartTime() {
        return startTime;
    }

    public void setStartTime(long startTime) {
        this.startTime = startTime;
    }

    public long getEndTime() {
        return endTime;
    }

    public void setEndTime(long endTime) {
        this.endTime = endTime;
    }

    public List<Span> getSpans() {
        return spans;
    }

    public void setSpans(List<Span> spans) {
        this.spans = spans;
    }

    public void addSpan(Span span) {
        this.spans.add(span);
    }

    public boolean isError() {
        return isError;
    }

    public void setError(boolean error) {
        isError = error;
    }
}
