package com.knigh.alibaba.demo.config;

public record DbConfig(String dbType, String url, String username, String password) {
    /** 防止密码被日志或异常信息带出 */
    @Override
    public String toString() {
        return "DbConfig[dbType=" + dbType + ", url=" + url + ", username=" + username + ", password=****]";
    }
}