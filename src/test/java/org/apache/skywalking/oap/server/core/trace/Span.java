package org.apache.skywalking.oap.server.core.trace;

import java.util.ArrayList;
import java.util.List;

public class Span {
    private String spanId;
    private String parentSpanId;
    private String operationName;
    private long startTime;
    private long endTime;
    private List<String> tags;

    public Span() {
        this.tags = new ArrayList<>();
    }

    public Span(String spanId, String parentSpanId, String operationName, long startTime, long endTime) {
        this.spanId = spanId;
        this.parentSpanId = parentSpanId;
        this.operationName = operationName;
        this.startTime = startTime;
        this.endTime = endTime;
        this.tags = new ArrayList<>();
    }

    public String getSpanId() {
        return spanId;
    }

    public void setSpanId(String spanId) {
        this.spanId = spanId;
    }

    public String getParentSpanId() {
        return parentSpanId;
    }

    public void setParentSpanId(String parentSpanId) {
        this.parentSpanId = parentSpanId;
    }

    public String getOperationName() {
        return operationName;
    }

    public void setOperationName(String operationName) {
        this.operationName = operationName;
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

    public List<String> getTags() {
        return tags;
    }

    public void setTags(List<String> tags) {
        this.tags = tags;
    }

    public void addTag(String tag) {
        this.tags.add(tag);
    }
}
