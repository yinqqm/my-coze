package com.knigh.alibaba.demo.service;

import com.alibaba.cloud.ai.graph.OverAllState;
import com.knigh.alibaba.demo.model.WorkflowEvent;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

@Component
public class RunEventBus {

    public static final String RUN_ID_KEY = "__runId";

    private final Map<String, Consumer<WorkflowEvent>> sinks = new ConcurrentHashMap<>();

    public void register(String runId, Consumer<WorkflowEvent> sink) { sinks.put(runId, sink); }

    public void unregister(String runId) { sinks.remove(runId); }

    /** runId 为空（同步 run 接口）或已注销时，静默忽略 */
    public void emit(String runId, WorkflowEvent event) {
        if (runId == null) return;
        Consumer<WorkflowEvent> sink = sinks.get(runId);
        if (sink != null) sink.accept(event);
    }

    public static String runIdOf(OverAllState state) {
        return state.value(RUN_ID_KEY).map(Object::toString).orElse(null);
    }
}