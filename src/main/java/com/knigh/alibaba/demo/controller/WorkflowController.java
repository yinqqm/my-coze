package com.knigh.alibaba.demo.controller;

import com.knigh.alibaba.demo.model.WorkflowDef;
import com.knigh.alibaba.demo.service.WorkflowService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;

@RestController
@RequestMapping("/api/workflows")
public class WorkflowController {

    private final WorkflowService service;

    public WorkflowController(WorkflowService service) {
        this.service = service;
    }

    /** 注册/更新工作流（JSON 即定义） */
/*    @PostMapping
    public Map<String, String> register(@RequestBody WorkflowDef def) throws Exception {
        service.register(def);
        return Map.of("id", def.id(), "status", "registered");
    }*/

    /** 保存并编译 */
    @PostMapping
    public WorkflowService.SaveResult save(@RequestBody WorkflowDef def) throws Exception {
        return service.save(def);
    }

/*    *//** 运行工作流 *//*
    @PostMapping("/{id}/run")
    public Map<String, Object> run(@PathVariable String id,
                                   @RequestBody Map<String, Object> inputs) {
        return service.run(id, inputs);
    }*/

    /** 从开始节点运行整个工作流（SSE） */
    @PostMapping(value = "/{id}/run/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter runStream(@PathVariable String id,
                                @RequestBody Map<String, Object> inputs,
                                HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-cache");
        response.setHeader("X-Accel-Buffering", "no");
        return service.runStream(id, inputs);
    }
}