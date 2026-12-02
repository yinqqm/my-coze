package com.knigh.alibaba.demo.service;

import com.knigh.alibaba.demo.config.DbConfig;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class MockDbQueryService implements DbQueryService {

    private static final Logger log = LoggerFactory.getLogger(MockDbQueryService.class);

    @Override
    public List<Map<String, Object>> query(DbConfig config, Object input) {
        // 注意：只记录连接的非敏感信息，不要输出密码
        log.info("[MOCK] 查询数据库 {} url={} user={} 入参={}",
                config.dbType(), config.url(), config.username(), input);

        //模拟错误
        if(StringUtils.containsIgnoreCase(input.toString(),"error")){
            int i = 2/0;
        }

        // TODO: 替换为真实的 JDBC 查询（根据 config 建立连接，并基于 input 构造查询）
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 1; i <= 2; i++) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", i);
            row.put("name", "mock_user_" + i);
            row.put("input", String.valueOf(input));
            row.put("source", config.dbType());
            rows.add(row);
        }
        return rows;
    }
}