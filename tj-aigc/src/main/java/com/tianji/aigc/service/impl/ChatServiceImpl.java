package com.tianji.aigc.service.impl;

import cn.hutool.core.date.DateUtil;
import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.ObjectUtil;
import com.tianji.aigc.config.SystemPromptConfig;
import com.tianji.aigc.config.ToolResultHolder;
import com.tianji.aigc.constants.Constant;
import com.tianji.aigc.enums.ChatEventTypeEnum;
import com.tianji.aigc.service.ChatService;
import com.tianji.aigc.service.ChatSessionService;
import com.tianji.aigc.vo.ChatEventVO;
import com.tianji.common.utils.UserContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.BoundHashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(prefix = "tj.ai",value = "chat-type",havingValue = "ENHANCE")
public class ChatServiceImpl implements ChatService {
    public static final ChatEventVO STOP_EVENT = ChatEventVO.builder().eventType(ChatEventTypeEnum.STOP.getValue()).build();
    private final ChatClient chatClient;
    private final SystemPromptConfig systemPromptConfig;
    private final ChatMemory chatMemory;
    private final StringRedisTemplate stringRedisTemplate;
    private final ChatSessionService chatSessionService;
    private final ChatClient openAiChatClient;
    // 存储大模型的生成状态，这里采用ConcurrentHashMap是确保线程安全
    // 目前的版本暂时用Map实现，如果考虑分布式环境的话，可以考虑用redis来实现
//    private static final Map<String, Boolean> GENERATE_STATUS = new ConcurrentHashMap<>();
    private final String GENERATE_STATUS_KEY="GENERATE_STATUS";
    private final VectorStore vectorStore;

    @Override
    public Flux<ChatEventVO> chat(String question, String sessionId) {
        BoundHashOperations<String, Object, Object> hashOps = stringRedisTemplate.boundHashOps(GENERATE_STATUS_KEY);
        // 大模型输出内容的缓存器，用于在输出中断后的数据存储
        var outputBuilder = new StringBuilder();
        //将会话id转为对话id
        String conversationId = ChatService.getConversationId(sessionId);
        //生成请求id
        String requestId = IdUtil.simpleUUID();

        //定义RAG增强
        QuestionAnswerAdvisor qaAdvisor = QuestionAnswerAdvisor.builder(vectorStore)
                .searchRequest(SearchRequest.builder()
                        .similarityThreshold(0.6) //相似度阈值
                        .topK(6)    //搜索的条数
                        .build())
                .build();

        //异步更新会话信息
        chatSessionService.update(sessionId,question, UserContext.getUser());

        return chatClient.prompt()
                .system(promptSystem -> promptSystem
                        .text(systemPromptConfig.getChatSystemMessage().get())  //系统提示词
                        .params(Map.of("now", DateUtil.now()))) //系统提示词中当前时间参数
                .advisors(advisor -> advisor
                        .advisors(qaAdvisor)    //添加RAG增强
                        .param(ChatMemory.CONVERSATION_ID,conversationId)   //设置对话记忆中的对话id
                )
                .toolContext(Map.of(Constant.REQUEST_ID,requestId)) //向工具中传递参数
                .user(question)    //问题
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
                .concatWith(Flux.defer(()->{    //结束标识
                    Map<String, Object> result = ToolResultHolder.get(requestId);
                    if(ObjectUtil.isNotEmpty(result)){//工具被调用了
                        //删除数据
                        ToolResultHolder.remove(requestId);
                        //向前端传递参数
                        return Flux.just(
                                ChatEventVO.builder()
                                        .eventType(ChatEventTypeEnum.PARAM.getValue())
                                        .eventData(result)
                                        .build(), STOP_EVENT);
                    }
                    return Flux.just(STOP_EVENT);   //结束标识
                }));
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

    /***
     * 把流给停下来
     * @param sessionId
     */
    @Override
    public void stop(String sessionId) {
        BoundHashOperations<String, Object, Object> hashOps = stringRedisTemplate.boundHashOps(GENERATE_STATUS_KEY);
        // 移除标记
        hashOps.delete(sessionId);
    }

    @Override
    public String chatText(String question) {
        return openAiChatClient.prompt()
                .system(promptSystem->promptSystem.text(systemPromptConfig.getTextSystemMessage().get()))
                .user(question)
                .call()
                .content();
    }
}
