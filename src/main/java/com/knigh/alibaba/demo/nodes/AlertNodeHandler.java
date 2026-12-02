package com.knigh.alibaba.demo.nodes;

import com.alibaba.cloud.ai.graph.action.NodeAction;
import com.knigh.alibaba.demo.model.NodeDef;
import com.knigh.alibaba.demo.model.WorkflowEvent;
import com.knigh.alibaba.demo.nodes.node.NodeHandler;
import com.knigh.alibaba.demo.service.RunEventBus;
import com.knigh.alibaba.demo.util.TemplateRenderer;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Component
public class AlertNodeHandler implements NodeHandler {

    private final RunEventBus bus;

    public AlertNodeHandler(RunEventBus bus) {
        this.bus = bus;
    }

    @Override public String type() { return "alert"; }

    @Override public String label() { return "弹窗提示"; }

    @Override
    public NodeAction build(NodeDef node) {
        String variable = node.cfg("variable", "").trim();
        String template = node.cfg("message", "");

        return state -> {
            Map<String, Object> vars = state.data();

            String message;
            if (!variable.isEmpty()) {                       // 指定变量：弹出它的值
                Object value = vars.get(variable);
                if (value == null)
                    throw new IllegalStateException("变量「" + variable + "」没有值，请检查它是否由上游节点产出");
                message = String.valueOf(value);
            } else if (!template.isBlank()) {                // 自定义模板
                message = TemplateRenderer.render(template, vars);
            } else {                                         // 兜底：全部上游变量
                message = dump(vars);
            }

            bus.emit(RunEventBus.runIdOf(state),
                    new WorkflowEvent("alert", node.id(), Map.of("message", message)));
            return Map.of();
        };
    }

    @Override
    public Set<String> outputKeys(NodeDef node) {
        return Set.of();
    }

    private String dump(Map<String, Object> vars) {
        return vars.entrySet().stream()
                .filter(e -> !InputNodeHandler.INPUTS_KEY.equals(e.getKey())
                        && !RunEventBus.RUN_ID_KEY.equals(e.getKey()))
                .map(e -> e.getKey() + ": " + e.getValue())
                .collect(Collectors.joining("\n"));
    }
}