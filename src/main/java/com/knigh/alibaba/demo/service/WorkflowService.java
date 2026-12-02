package com.knigh.alibaba.demo.service;

import com.alibaba.cloud.ai.graph.CompiledGraph;
import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.exception.GraphStateException;
import com.knigh.alibaba.demo.engine.WorkflowCompiler;
import com.knigh.alibaba.demo.engine.WorkflowRepository;
import com.knigh.alibaba.demo.model.EdgeDef;
import com.knigh.alibaba.demo.model.NodeDef;
import com.knigh.alibaba.demo.model.WorkflowDef;
import com.knigh.alibaba.demo.model.WorkflowEvent;
import com.knigh.alibaba.demo.nodes.InputNodeHandler;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class WorkflowService {

    public record SaveResult(String id, String status) {
    }

    private final WorkflowRepository repo;
    private final WorkflowCompiler compiler;
    private final RunEventBus bus;
    private final ExecutorService executor;
    private final Map<String, CompiledGraph> cache = new ConcurrentHashMap<>();

    public WorkflowService(WorkflowRepository repo, WorkflowCompiler compiler,
                           RunEventBus bus, ExecutorService workflowExecutor) {
        this.repo = repo;
        this.compiler = compiler;
        this.bus = bus;
        this.executor = workflowExecutor;
    }

    /**
     * 保存 = 校验开始节点 + 编译，全部通过才落盘
     */
    public SaveResult save(WorkflowDef def) throws Exception {
        WorkflowRepository.checkId(def.id());
        checkStartNode(def);
        compiler.compile(def);
        repo.save(def);
        cache.remove(def.id());
        return new SaveResult(def.id(), "compiled");
    }

    public List<WorkflowDef> list() {
        return repo.list();
    }

    public Optional<WorkflowDef> find(String id) {
        return repo.find(id);
    }
    public Map<String, Object> run(String workflowId, Map<String, Object> inputs) {
        CompiledGraph graph = cache.get(workflowId);
        if (graph == null) throw new NoSuchElementException("工作流不存在: " + workflowId);

        Optional<OverAllState> result = graph.call(Map.of(InputNodeHandler.INPUTS_KEY, inputs));
        Map<String, Object> data = new HashMap<>(result.map(OverAllState::data).orElse(Map.of()));
        data.remove(InputNodeHandler.INPUTS_KEY);
        return data;
    }

    public SseEmitter runStream(String id, Map<String, Object> inputs) {
        WorkflowDef def = repo.find(id).orElseThrow(() -> new NoSuchElementException("工作流不存在: " + id));
        CompiledGraph graph = cache.computeIfAbsent(id, k -> {
            try {
                return compiler.compile(def);
            } catch (GraphStateException e) {
                throw new IllegalArgumentException("编译失败: " + e.getMessage(), e);
            }
        });

        String runId = UUID.randomUUID().toString();
        SseEmitter emitter = new SseEmitter(TimeUnit.MINUTES.toMillis(5));
        AtomicBoolean closed = new AtomicBoolean(false);
        Runnable cleanup = () -> {
            closed.set(true);
            bus.unregister(runId);
        };
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(e -> cleanup.run());
        bus.register(runId, ev -> send(emitter, closed, ev));

        executor.submit(() -> {
            try {
                send(emitter, closed, new WorkflowEvent("run_start", null, Map.of("runId", runId)));
                Optional<OverAllState> result = graph.call(
                        Map.of(InputNodeHandler.INPUTS_KEY, inputs, RunEventBus.RUN_ID_KEY, runId));
                Map<String, Object> outputs = new HashMap<>(result.map(OverAllState::data).orElse(Map.of()));
                outputs.remove(InputNodeHandler.INPUTS_KEY);
                outputs.remove(RunEventBus.RUN_ID_KEY);
                send(emitter, closed, new WorkflowEvent("run_end", null, outputs));
            } catch (Throwable t) {
                send(emitter, closed, new WorkflowEvent("error", null,
                        Map.of("message", String.valueOf(t.getMessage()))));
            } finally {
                cleanup.run();
                emitter.complete();
            }
        });
        return emitter;
    }

    /**
     * 有且只有一个开始节点（输入节点）；它不能有上游；其余节点都必须能从它到达
     */
    private void checkStartNode(WorkflowDef def) {
        List<NodeDef> nodes = def.nodes() == null ? List.of() : def.nodes();
        List<EdgeDef> edges = def.edges() == null ? List.of() : def.edges();

        List<NodeDef> starts = nodes.stream().filter(n -> "input".equals(n.type())).toList();
        if (starts.size() != 1) throw new IllegalArgumentException("工作流必须有且只有一个开始节点（输入节点）");

        String start = starts.get(0).id();
        if (edges.stream().anyMatch(e -> e.to().equals(start)))
            throw new IllegalArgumentException("开始节点不能有上游连线");

        Set<String> reach = new HashSet<>(Set.of(start));
        Deque<String> q = new ArrayDeque<>(reach);
        while (!q.isEmpty()) {
            String cur = q.poll();
            edges.stream().filter(e -> e.from().equals(cur)).forEach(e -> {
                if (reach.add(e.to())) q.add(e.to());
            });
        }
        nodes.stream().filter(n -> !reach.contains(n.id())).findFirst().ifPresent(n -> {
            throw new IllegalArgumentException("节点「" + (n.name() == null ? n.id() : n.name()) + "」没有与开始节点连通");
        });
    }

    private void send(SseEmitter emitter, AtomicBoolean closed, WorkflowEvent ev) {
        if (closed.get()) return;
        try {
            synchronized (emitter) {
                emitter.send(SseEmitter.event().name(ev.type()).data(ev, MediaType.APPLICATION_JSON));
            }
        } catch (Exception e) {
            closed.set(true);
        }
    }
}