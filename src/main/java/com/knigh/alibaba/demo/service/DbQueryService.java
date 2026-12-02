package com.knigh.alibaba.demo.service;

import com.knigh.alibaba.demo.config.DbConfig;

import java.util.List;
import java.util.Map;

public interface DbQueryService {
    /**
     * @param config 数据库连接配置
     * @param input  来自上游节点的数据（单个变量的值，或全部上游变量组成的 Map）
     * @return 查询到的行，每行是 列名 -> 值
     */
    List<Map<String, Object>> query(DbConfig config, Object input);
}