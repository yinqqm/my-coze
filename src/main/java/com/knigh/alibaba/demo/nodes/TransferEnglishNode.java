package com.knigh.alibaba.demo.nodes;

import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.action.NodeAction;
import com.knigh.alibaba.demo.constant.Constant;
import org.springframework.ai.chat.client.ChatClient;
import reactor.core.publisher.Flux;

import java.util.Map;

/**
 * 通过实现NodeAction的方式来定义图上的节点。
 * 注意该类不是一个Spring Bean无法被Spring 容器管理
 */
public class TransferEnglishNode implements NodeAction {

    private final ChatClient chatClient;

    public TransferEnglishNode(ChatClient chatClient) {
        this.chatClient = chatClient;
    }


    @Override
    public Map<String, Object> apply(OverAllState state) throws Exception {
        //从状态机中获取用户输入的message
        String sentence = state.value(Constant.GraphKeyName.SENTENCE, "");
        //调用模型，流式输出返回
        Flux<String> content = chatClient.prompt().user(t -> t.text(
                """
                        根据输入的句子: {sentence}
                        翻译成英文
                        """
        ).param("sentence", sentence)).stream().content();
        StringBuilder sb = new StringBuilder();
        //追加到StringBuilder中
        content.doOnNext(sb::append).blockLast();
        return Map.of(Constant.GraphKeyName.ENGLISH, sb.toString());
    }
}
