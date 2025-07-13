package com.tianji.aigc.agent;

import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.ObjectUtil;
import com.tianji.aigc.config.ToolResultHolder;
import com.tianji.aigc.constants.Constant;
import com.tianji.aigc.enums.ChatEventTypeEnum;
import com.tianji.aigc.service.ChatService;
import com.tianji.aigc.service.ChatSessionService;
import com.tianji.aigc.vo.ChatEventVO;
import com.tianji.common.utils.UserContext;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.data.redis.core.BoundHashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import reactor.core.publisher.Flux;

import java.util.Map;

@Slf4j
public abstract class AbstractAgent implements Agent{

    @Resource
    private ChatClient chatClient;
    @Resource
    private ChatService chatService;
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private ChatMemory chatMemory;
    @Resource
    private ChatSessionService chatSessionService;

    private final String GENERATE_STATUS_KEY="GENERATE_STATUS";

    public static final ChatEventVO STOP_EVENT = ChatEventVO.builder().eventType(ChatEventTypeEnum.STOP.getValue()).build();

    @Override
    public Flux<ChatEventVO> processStream(String question, String sessionId) {
        String requestId = generateRequestId();

        BoundHashOperations<String, Object, Object> hashOps = stringRedisTemplate.boundHashOps(GENERATE_STATUS_KEY);
        // 大模型输出内容的缓存器，用于在输出中断后的数据存储
        var outputBuilder = new StringBuilder();
        //将会话id转为对话id
        String conversationId = ChatService.getConversationId(sessionId);
        //异步更新会话信息
        chatSessionService.update(sessionId,question, UserContext.getUser());

        return chatClient.prompt()
                .system(promptSystemSpec -> promptSystemSpec.text(systemMessage()).params(systemMessageParams()))
                .advisors(advisorSpec -> advisorSpec.advisors(advisors()).params(advisorParams(sessionId,requestId)))
                .tools(tools())
                .toolContext(toolContext(sessionId,requestId))
                .user(question)
                .stream()   //流式模式
                .chatResponse() //把 AI 返回的流式结果，封装成一个完整的 “响应对象”
                .doFirst(()->hashOps.put(sessionId,"true"))   // 第一次输出内容时执行
                .doOnError(throwable -> hashOps.delete(sessionId))  // 出现异常时，删除标识
                .doOnComplete(()->hashOps.delete(sessionId))// 完成时执行，删除标识
                .doOnCancel(()->
                        // 当输出被取消时，保存输出的内容到历史记录中
                        saveStopHistoryRecord(conversationId,outputBuilder.toString()))
                .takeWhile(response -> hashOps.get(sessionId)!=null) // 通过返回值来控制Flux流是否继续，true：继续，false：终止
                .map(chatResponse -> {
                    // 获取大模型的输出的内容
                    String text = chatResponse.getResult().getOutput().getText();
                    outputBuilder.append(text);

                    //获取消息结束的原因
                    String finishReason = chatResponse.getResult().getMetadata().getFinishReason();
                    if(finishReason.equals(Constant.STOP)){//只处理最后一次
                        //获取消息id
                        String messageId = chatResponse.getMetadata().getId();
                        //将消息id与请求id进行关联
                        ToolResultHolder.put(messageId,Constant.REQUEST_ID,requestId);
                    }

                    return ChatEventVO.builder()
                            .eventData(text)
                            .eventType(ChatEventTypeEnum.DATA.getValue())
                            .build();
                })
                .concatWith(Flux.defer(()->{
                    Map<String, Object> result = ToolResultHolder.get(requestId);
                    if(ObjectUtil.isNotEmpty(result)){//工具被调用了
                        //删除数据
                        ToolResultHolder.remove(requestId);
                        //像前端传递参数
                        return Flux.just(
                                ChatEventVO.builder()
                                        .eventType(ChatEventTypeEnum.PARAM.getValue())
                                        .eventData(result)
                                        .build(), STOP_EVENT);
                    }
                    return Flux.just(STOP_EVENT);   //结束标识
                }));
    }

    @Override
    public String process(String question, String sessionId) {
        String requestId = generateRequestId();
        //异步更新会话信息
        chatSessionService.update(sessionId,question, UserContext.getUser());
        return chatClient.prompt()
                .system(promptSystemSpec -> promptSystemSpec.text(systemMessage()).params(systemMessageParams()))
                .advisors(advisorSpec -> advisorSpec.advisors(advisors()).params(advisorParams(sessionId,requestId)))
                .tools(tools())
                .toolContext(toolContext(sessionId,requestId))
                .user(question)
                .call()
                .content();
    }

    @Override
    public void stop(String sessionId) {
        BoundHashOperations<String, Object, Object> hashOps = stringRedisTemplate.boundHashOps(GENERATE_STATUS_KEY);
        // 移除标记
        hashOps.delete(sessionId);
    }

    @Override
    public Map<String, Object> advisorParams(String sessionId, String requestId) {
        var conversationId = ChatService.getConversationId(sessionId);
        return Map.of(ChatMemory.CONVERSATION_ID, conversationId);
    }

    private String generateRequestId() {
        return IdUtil.fastSimpleUUID();
    }

    /**
     * 保存停止输出的记录
     *
     * @param conversationId 会话id
     * @param content        大模型输出的内容
     */
    private void saveStopHistoryRecord(String conversationId, String content) {
        this.chatMemory.add(conversationId, new AssistantMessage(content));
    }
}
