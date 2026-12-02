package com.knigh.alibaba.demo.model;

import java.util.List;

public record WorkflowDef(String id, String name, List<NodeDef> nodes, List<EdgeDef> edges) {
}
