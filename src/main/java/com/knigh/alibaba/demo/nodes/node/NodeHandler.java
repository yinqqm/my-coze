package com.knigh.alibaba.demo.nodes.node;

import com.alibaba.cloud.ai.graph.action.NodeAction;
import com.knigh.alibaba.demo.model.NodeDef;

import java.util.Set;

public interface NodeHandler {
    /** 对应 JSON 中的 type */
    String type();

    /** 构建节点的执行逻辑 */
    NodeAction build(NodeDef node);

    /** 该节点会写入哪些状态 key（用于注册 KeyStrategy） */
    Set<String> outputKeys(NodeDef node);

    /** 前端面板显示名 */
    default String label() { return type(); }
}