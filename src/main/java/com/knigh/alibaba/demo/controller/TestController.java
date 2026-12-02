package com.knigh.alibaba.demo.controller;

import com.alibaba.cloud.ai.graph.CompiledGraph;
import com.alibaba.cloud.ai.graph.OverAllState;
import com.knigh.alibaba.demo.constant.Constant;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class TestController {

    @Resource
    private CompiledGraph compiledGraph;

    @GetMapping("/test")
    public Map<String, Object> test(String msg) {
        OverAllState overAllState = compiledGraph.call(Map.of(Constant.GraphKeyName.MSG, msg)).get();
        return overAllState.data();
    }
}
