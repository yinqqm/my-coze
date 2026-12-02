package com.knigh.alibaba.demo.config;

import org.springframework.context.annotation.*;
import java.util.concurrent.*;

@Configuration
public class WorkflowExecutorConfig {
    @Bean(destroyMethod = "shutdown")
    public ExecutorService workflowExecutor() {
        return Executors.newCachedThreadPool();   // 生产环境建议换成有界线程池
    }
}