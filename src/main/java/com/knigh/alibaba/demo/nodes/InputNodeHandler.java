package com.knigh.alibaba.demo.nodes;

import com.alibaba.cloud.ai.graph.action.NodeAction;
import com.knigh.alibaba.demo.model.NodeDef;
import com.knigh.alibaba.demo.nodes.node.NodeHandler;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class InputNodeHandler implements NodeHandler {

    public static final String INPUTS_KEY = "inputs";

    @Override public String label() { return "开始输入"; }

    @Override
    public String type() { return "input"; }

    @Override
    @SuppressWarnings("unchecked")
    public NodeAction build(NodeDef node) {
        List<Map<String, String>> mappings = node.cfg("mappings", List.of());
        return state -> {
            Map<String, Object> inputs = (Map<String, Object>) state.value(INPUTS_KEY).orElse(Map.of());
            Map<String, Object> out = new HashMap<>();
            for (Map<String, String> m : mappings) {
                out.put(m.get("variable"), inputs.get(m.get("inputKey")));
            }
            return out;
        };
    }

    @Override
    public Set<String> outputKeys(NodeDef node) {
        List<Map<String, String>> mappings = node.cfg("mappings", List.of());
        Set<String> keys = new HashSet<>();
        mappings.forEach(m -> keys.add(m.get("variable")));
        return keys;
    }
}