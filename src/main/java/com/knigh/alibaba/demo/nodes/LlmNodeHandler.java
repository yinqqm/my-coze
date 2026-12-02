package com.knigh.alibaba.demo.nodes;

import com.alibaba.cloud.ai.graph.action.NodeAction;
import com.knigh.alibaba.demo.model.NodeDef;
import com.knigh.alibaba.demo.model.WorkflowEvent;
import com.knigh.alibaba.demo.nodes.node.NodeHandler;
import com.knigh.alibaba.demo.service.RunEventBus;
import com.knigh.alibaba.demo.util.TemplateRenderer;
import org.springframework.ai.chat.messages.*;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class LlmNodeHandler implements NodeHandler {

    private final ChatModel chatModel;
    private final RunEventBus bus;
    public LlmNodeHandler(ChatModel chatModel, RunEventBus bus) {
        this.chatModel = chatModel;
        this.bus = bus;
    }

    @Override public String label() { return "大模型"; }

    @Override
    public String type() { return "llm"; }

    @Override
    public NodeAction build(NodeDef node) {
        String model = node.cfg("model", null);
        String systemPrompt = node.cfg("systemPrompt", "");
        String userPrompt = node.cfg("userPrompt", "");
        Number temperature = node.cfg("temperature", null);
        String outputVar = node.cfg("outputVariable", "result");

        return state -> {
            Map<String, Object> vars = state.data();
            String runId = RunEventBus.runIdOf(state);

            List<Message> messages = new ArrayList<>();
            String sys = TemplateRenderer.render(systemPrompt, vars);
            if (!sys.isBlank()) messages.add(new SystemMessage(sys));
            messages.add(new UserMessage(TemplateRenderer.render(userPrompt, vars)));

            OpenAiChatOptions.Builder opts = OpenAiChatOptions.builder();
            if (model != null) opts.model(model);
            if (temperature != null) opts.temperature(temperature.doubleValue());

            StringBuilder full = new StringBuilder();
            chatModel.stream(new Prompt(messages, opts.build()))
                    .doOnNext(resp -> {
                        if (resp.getResult() == null || resp.getResult().getOutput() == null) return;
                        String delta = resp.getResult().getOutput().getText();
                        if (delta == null || delta.isEmpty()) return;
                        full.append(delta);
                        bus.emit(runId, new WorkflowEvent("token", node.id(),
                                Map.of("variable", outputVar, "delta", delta)));
                    })
                    .blockLast();   // 节点本身跑在工作线程里，阻塞等待流结束即可

            return Map.of(outputVar, full.toString());
        };
    }

    @Override
    public Set<String> outputKeys(NodeDef node) {
        return Set.of(node.cfg("outputVariable", "result"));
    }
}