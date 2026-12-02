package com.knigh.alibaba.demo.model;

import java.util.Map;

public record NodeDef(String id, String type, String name,
                      Map<String, Object> config, Map<String, Object> position) {
    @SuppressWarnings("unchecked")
    public <T> T cfg(String key, T defaultValue) {
        if (config == null || config.get(key) == null) return defaultValue;
        return (T) config.get(key);
    }
}