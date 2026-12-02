package com.knigh.alibaba.demo.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.knigh.alibaba.demo.model.WorkflowDef;
import com.knigh.alibaba.demo.nodes.node.NodeHandler;
import com.knigh.alibaba.demo.service.WorkflowService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;


@Controller
public class PageController {

    private final WorkflowService service;
    private final List<NodeHandler> handlers;
    private final ObjectMapper mapper;

    public PageController(WorkflowService service, List<NodeHandler> handlers, ObjectMapper mapper) {
        this.service = service;
        this.handlers = handlers;
        this.mapper = mapper;
    }

    @GetMapping("/")
    public String index() {
        return "redirect:/editor";
    }

    @GetMapping("/editor")
    public String editor(@RequestParam(required = false) String id, Model model) throws Exception {
        model.addAttribute("nodeTypes", handlers.stream()
                .map(h -> Map.of("type", h.type(), "label", h.label())).toList());
        model.addAttribute("workflows", service.list().stream().map(w -> Map.of(
                "id", w.id(),
                "name", (w.name() == null || w.name().isBlank()) ? w.id() : w.name())).toList());

        List<Map<String, String>> nodeTypes = new ArrayList<>();


        String json = null;
        if (id != null && !id.isBlank()) {
            WorkflowDef def = service.find(id).orElse(null);
            if (def != null) json = mapper.writeValueAsString(def);
        }
        model.addAttribute("workflowJson", json);
        return "editor";
    }
}