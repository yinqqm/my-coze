package com.knigh.alibaba.demo.config;

import com.alibaba.cloud.ai.graph.CompiledGraph;
import com.alibaba.cloud.ai.graph.KeyStrategy;
import com.alibaba.cloud.ai.graph.KeyStrategyFactory;
import com.alibaba.cloud.ai.graph.StateGraph;
import com.alibaba.cloud.ai.graph.action.AsyncNodeAction;
import com.alibaba.cloud.ai.graph.exception.GraphStateException;
import com.alibaba.cloud.ai.graph.state.strategy.ReplaceStrategy;
import com.knigh.alibaba.demo.constant.Constant;
import com.knigh.alibaba.demo.nodes.GenSentenceNode;
import com.knigh.alibaba.demo.nodes.TransferEnglishNode;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Map;

@Configuration
public class TestGraphConfig {

    @Bean
    public CompiledGraph testGraph(ChatClient.Builder chatClientBuilder) throws GraphStateException {
        KeyStrategyFactory keyStrategyFactory = new KeyStrategyFactory() {
            @Override
            public Map<String, KeyStrategy> apply() {
                return Map.of(
                        Constant.GraphKeyName.MSG, new ReplaceStrategy(),
                        Constant.GraphKeyName.SENTENCE, new ReplaceStrategy(),
                        Constant.GraphKeyName.ENGLISH, new ReplaceStrategy()
                );
            }
        };
        // 定义图，设置名字和key的策略工厂
        StateGraph testGraph = new StateGraph("testGraph", keyStrategyFactory);
        //在图中添加节点
        testGraph.addNode("genSentence", AsyncNodeAction.node_async(new GenSentenceNode(chatClientBuilder.build())));
        testGraph.addNode("transferEnglish", AsyncNodeAction.node_async(new TransferEnglishNode(chatClientBuilder.build())));

        //添加边
        testGraph.addEdge(StateGraph.START, "genSentence");
        testGraph.addEdge("genSentence", "transferEnglish");
        testGraph.addEdge("transferEnglish", StateGraph.END);

        //对图编译

        return testGraph.compile();
    }
}
