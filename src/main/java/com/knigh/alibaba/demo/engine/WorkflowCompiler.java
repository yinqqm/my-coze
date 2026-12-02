package com.knigh.alibaba.demo.engine;

import com.alibaba.cloud.ai.graph.CompiledGraph;
import com.alibaba.cloud.ai.graph.KeyStrategy;
import com.alibaba.cloud.ai.graph.KeyStrategyFactory;
import com.alibaba.cloud.ai.graph.StateGraph;
import com.alibaba.cloud.ai.graph.action.NodeAction;
import com.alibaba.cloud.ai.graph.exception.GraphStateException;
import com.alibaba.cloud.ai.graph.state.strategy.ReplaceStrategy;
import com.knigh.alibaba.demo.model.EdgeDef;
import com.knigh.alibaba.demo.model.NodeDef;
import com.knigh.alibaba.demo.model.WorkflowDef;
import com.knigh.alibaba.demo.model.WorkflowEvent;
import com.knigh.alibaba.demo.nodes.InputNodeHandler;
import com.knigh.alibaba.demo.nodes.node.NodeHandler;
import com.knigh.alibaba.demo.service.RunEventBus;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.alibaba.cloud.ai.graph.StateGraph.END;
import static com.alibaba.cloud.ai.graph.StateGraph.START;
import static com.alibaba.cloud.ai.graph.action.AsyncNodeAction.node_async;

@Component
public class WorkflowCompiler {

    private final Map<String, NodeHandler> handlers;
    private final RunEventBus bus;
    public WorkflowCompiler(List<NodeHandler> handlerList, RunEventBus bus) {
        this.handlers = handlerList.stream()
                .collect(Collectors.toMap(NodeHandler::type, Function.identity()));
        this.bus = bus;
    }

    public CompiledGraph compile(WorkflowDef def) throws GraphStateException {
        validate(def);

        // 1. 收集所有状态 key，统一使用 Replace 策略
        Set<String> keys = new HashSet<>();
        // 收集 key 时增加
        keys.add(RunEventBus.RUN_ID_KEY);
        keys.add(InputNodeHandler.INPUTS_KEY);
        for (NodeDef n : def.nodes()) {
            keys.addAll(handlers.get(n.type()).outputKeys(n));
        }
        KeyStrategyFactory ksf = () -> {
            Map<String, KeyStrategy> m = new HashMap<>();
            keys.forEach(k -> m.put(k, new ReplaceStrategy()));
            return m;
        };

        StateGraph graph = new StateGraph(def.id(), ksf);

        // 2. 加节点
        for (NodeDef n : def.nodes()) {
            NodeAction action = traced(n, handlers.get(n.type()).build(n));
            graph.addNode(n.id(), node_async(action));
        }

        // 3. 加边，并自动补 START / END
        Set<String> hasIn = new HashSet<>();
        Set<String> hasOut = new HashSet<>();
        for (EdgeDef e : def.edges()) {
            graph.addEdge(e.from(), e.to());
            hasOut.add(e.from());
            hasIn.add(e.to());
        }
        for (NodeDef n : def.nodes()) {
            if (!hasIn.contains(n.id())) {
                graph.addEdge(START, n.id());
            }
            if (!hasOut.contains(n.id())) {
                graph.addEdge(n.id(), END);
            }
        }

        return graph.compile();
    }

    private void validate(WorkflowDef def) {
        if (def.nodes() == null || def.nodes().isEmpty())
            throw new IllegalArgumentException("工作流至少需要一个节点");

        Set<String> ids = new HashSet<>();
        for (NodeDef n : def.nodes()) {
            if (!ids.add(n.id())) throw new IllegalArgumentException("节点 id 重复: " + n.id());
            if (!handlers.containsKey(n.type()))
                throw new IllegalArgumentException("不支持的节点类型: " + n.type());
        }
        List<EdgeDef> edges = def.edges() == null ? List.of() : def.edges();
        for (EdgeDef e : edges) {
            if (!ids.contains(e.from()) || !ids.contains(e.to()))
                throw new IllegalArgumentException("连线引用了不存在的节点: " + e);
        }
        assertAcyclic(ids, edges);
    }

    /** 简单的环检测（Kahn 算法） */
    private void assertAcyclic(Set<String> ids, List<EdgeDef> edges) {
        Map<String, Integer> indeg = new HashMap<>();
        ids.forEach(i -> indeg.put(i, 0));
        edges.forEach(e -> indeg.merge(e.to(), 1, Integer::sum));
        Deque<String> q = new ArrayDeque<>();
        indeg.forEach((k, v) -> { if (v == 0) q.add(k); });
        int visited = 0;
        while (!q.isEmpty()) {
            String cur = q.poll();
            visited++;
            for (EdgeDef e : edges) {
                if (e.from().equals(cur) && indeg.merge(e.to(), -1, Integer::sum) == 0) q.add(e.to());
            }
        }
        if (visited != ids.size()) throw new IllegalArgumentException("工作流存在环，当前版本暂不支持循环");
    }

    private NodeAction traced(NodeDef n, NodeAction delegate) {
        return state -> {
            String runId = RunEventBus.runIdOf(state);
            bus.emit(runId, new WorkflowEvent("node_start", n.id(), Map.of("type", n.type())));
            try {
                Map<String, Object> out = delegate.apply(state);
                bus.emit(runId, new WorkflowEvent("node_end", n.id(), out));
                return out;
            } catch (Exception e) {
                bus.emit(runId, new WorkflowEvent("node_error", n.id(),
                        Map.of("message", String.valueOf(e.getMessage()))));
                throw e;
            }
        };
    }
}