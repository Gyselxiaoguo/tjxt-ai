package com.tianji.aigc.advisor;


import cn.hutool.core.map.MapUtil;
import cn.hutool.core.util.StrUtil;
import com.tianji.aigc.constants.Constant;
import com.tianji.aigc.enums.AgentTypeEnum;
import com.tianji.aigc.memory.MyChatMemoryRepository;
import com.tianji.aigc.memory.RedisChatMemoryRepository;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.client.advisor.api.AdvisorChain;
import org.springframework.ai.chat.client.advisor.api.BaseAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;

import java.util.Map;

/***
 * 记录优化
 */
public class RecordOptimizationAdvisor implements BaseAdvisor {
    public static final String OPTIMIZATION="optimization";
    private final MyChatMemoryRepository myChatMemoryRepository;

    public RecordOptimizationAdvisor(MyChatMemoryRepository myChatMemoryRepository) {
        this.myChatMemoryRepository = myChatMemoryRepository;
    }

    @Override
    public ChatClientRequest before(ChatClientRequest chatClientRequest, AdvisorChain advisorChain) {
        UserMessage userMessage = chatClientRequest.prompt().getUserMessage();  //获取对话框中最后一条用户消息
        //标识是否需要优化记录，在after中进行判断
        AgentTypeEnum agentType = AgentTypeEnum.agentNameOf(userMessage.getText());
        chatClientRequest.context().put(OPTIMIZATION,agentType!=null);
        return chatClientRequest;
    }

    @Override
    public ChatClientResponse after(ChatClientResponse chatClientResponse, AdvisorChain advisorChain) {
        //获取大模型的响应内容
        ChatResponse chatResponse = chatClientResponse.chatResponse();
        //判断内容是否为智能体名称，如果是，优化记录；否则无需优化
        String text = chatResponse.getResult().getOutput().getText();
        AgentTypeEnum agentType = AgentTypeEnum.agentNameOf(text);
        String conversationId = MapUtil.getStr(chatClientResponse.context(), ChatMemory.CONVERSATION_ID);
        if(agentType!=null){
            //需要优化
            myChatMemoryRepository.optimization(conversationId);
        }
        Map<String, Object> context = chatClientResponse.context();
        if(MapUtil.getBool(context,OPTIMIZATION,false)){
            //输入给大模型的内容为智能体的名称，需要优化记录，并且是在最后的数据时进行处理
            String finishReason = chatResponse.getResult().getMetadata().getFinishReason();
            if(StrUtil.equals(finishReason, Constant.STOP)){
                myChatMemoryRepository.optimization(conversationId);
            }
        }
        return chatClientResponse;
    }

    @Override
    public int getOrder() {
        return Advisor.DEFAULT_CHAT_MEMORY_PRECEDENCE_ORDER-100;
    }
}
