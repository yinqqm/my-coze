package com.knigh.alibaba.demo.nodes;

import com.alibaba.cloud.ai.graph.action.NodeAction;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.knigh.alibaba.demo.config.DbConfig;
import com.knigh.alibaba.demo.model.NodeDef;
import com.knigh.alibaba.demo.nodes.node.NodeHandler;
import com.knigh.alibaba.demo.service.DbQueryService;
import com.knigh.alibaba.demo.service.RunEventBus;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
public class DbNodeHandler  implements NodeHandler {

    private static final Map<String, String> URL_PREFIX = Map.of(
            "mysql", "jdbc:mysql://",
            "postgresql", "jdbc:postgresql://");

    private final DbQueryService dbQueryService;
    private final ObjectMapper mapper;

    public DbNodeHandler(DbQueryService dbQueryService, ObjectMapper mapper) {
        this.dbQueryService = dbQueryService;
        this.mapper = mapper;
    }

    @Override public String type() { return "db"; }

    @Override public String label() { return "数据库查询"; }
    @Override
    public NodeAction build(NodeDef node) {

        DbConfig dbConfig = dbConfig(node);                       // 编译期校验，不合法则保存失败
        String inputVar = node.cfg("inputVariable", "").trim();
        String outputVar = outputVar(node);

//        String dbType = node.cfg("dbType", "mysql");
//        String username = node.cfg("username", "root");
//        String password = node.cfg("password", "12345");
//        String dbName = node.cfg("dbName", "test");
//        String outputVar = node.cfg("dbOutputVariable", "db_result");
        return state -> {
            Map<String, Object> vars = state.data();

            // 1. 获取上游节点的数据
            Object input;
            if (!inputVar.isEmpty()) {
                input = vars.get(inputVar);
                if (input == null)
                    throw new IllegalStateException("变量「" + inputVar + "」没有值，请检查它是否由上游节点产出");
            } else {
                input = upstreamSnapshot(vars);                   // 未指定则传入全部上游变量
            }

            // 2. 查询数据库（目前为 mock）
            List<Map<String, Object>> rows = dbQueryService.query(dbConfig, input);

            // 3. 以 JSON 文本写回工作流，下游用 {{outputVar}} 引用
            return Map.of(outputVar, mapper.writeValueAsString(rows));
        };
    }

    @Override
    public Set<String> outputKeys(NodeDef node) {
        return Set.of(outputVar(node));
    }

    private String outputVar(NodeDef node) {
        String v = node.cfg("outputVariable", "db_result").trim();
        if (v.isEmpty()) throw new IllegalArgumentException("数据库节点的输出变量名不能为空");
        return v;
    }

    private DbConfig dbConfig(NodeDef node) {
        String type = node.cfg("dbType", "").trim().toLowerCase();
        if (type.equals("pg")) type = "postgresql";
        String prefix = URL_PREFIX.get(type);
        if (prefix == null)
            throw new IllegalArgumentException("不支持的数据库类型: " + node.cfg("dbType", "") + "（支持 mysql、postgresql）");

        String url = node.cfg("url", "").trim();
        if (!url.startsWith(prefix))
            throw new IllegalArgumentException("数据库地址应以 " + prefix + " 开头");

        String username = node.cfg("username", "").trim();
        if (username.isEmpty()) throw new IllegalArgumentException("数据库用户名不能为空");

        return new DbConfig(type, url, username, node.cfg("password", ""));
    }

    private Map<String, Object> upstreamSnapshot(Map<String, Object> vars) {
        Map<String, Object> copy = new LinkedHashMap<>(vars);
        copy.remove(InputNodeHandler.INPUTS_KEY);
        copy.remove(RunEventBus.RUN_ID_KEY);
        return copy;
    }
}
