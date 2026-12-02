package com.knigh.alibaba.demo.model;

public record WorkflowEvent(String type, String nodeId, Object data) {}