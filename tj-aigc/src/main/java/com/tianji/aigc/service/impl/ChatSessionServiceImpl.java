package com.tianji.aigc.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollStreamUtil;
import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.RandomUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.tianji.aigc.config.SessionProperties;
import com.tianji.aigc.entity.ChatSession;
import com.tianji.aigc.enums.MessageTypeEnum;
import com.tianji.aigc.mapper.ChatSessionMapper;
import com.tianji.aigc.memory.MessageUtil;
import com.tianji.aigc.memory.MyAssistantMessage;
import com.tianji.aigc.service.ChatService;
import com.tianji.aigc.service.ChatSessionService;
import com.tianji.aigc.vo.ChatSessionVO;
import com.tianji.aigc.vo.MessageVO;
import com.tianji.aigc.vo.SessionVO;
import com.tianji.common.exceptions.BizIllegalException;
import com.tianji.common.utils.CollUtils;
import com.tianji.common.utils.UserContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ChatSessionServiceImpl extends ServiceImpl<ChatSessionMapper, ChatSession> implements ChatSessionService {

    private final SessionProperties sessionProperties;
    private final ChatMemory chatMemory;

    @Override
    public SessionVO createSession(Integer num) {
        var sessionVO = BeanUtil.toBean(sessionProperties, SessionVO.class);
        // 随机获取examples。随机抽取指定数量（num 个）的不重复示例，返回一个新的示例列表
        sessionVO.setExamples(RandomUtil.randomEleList(sessionProperties.getExamples(), num));

        // 随机生成sessionId
        sessionVO.setSessionId(IdUtil.fastSimpleUUID());

        // 构建持久化对象，并持久化
        var chatSession = ChatSession.builder()
                .sessionId(sessionVO.getSessionId())
                .userId(UserContext.getUser())
                .build();
        super.save(chatSession);

        return sessionVO;
    }

    @Override
    public List<SessionVO.Example> hotQuestion(Integer num) {
        return RandomUtil.randomEleList(sessionProperties.getExamples(), num);
    }

    @Override
    public List<MessageVO> queryBySessionId(String sessionId) {
        //1.获得对话id
        String conversationId = ChatService.getConversationId(sessionId);
        //2.从redis中获得历史记录
        List<Message> messageList = chatMemory.get(conversationId); //底层调用findByConversationId（）
        //3.过滤并转换为消息列表
        return messageList.stream()
                .filter(message -> message.getMessageType() == MessageType.ASSISTANT || message.getMessageType() == MessageType.USER)
                .map(message -> {
                    if(message instanceof MyAssistantMessage){
                        return MessageVO.builder()
                                .type(MessageTypeEnum.valueOf(message.getMessageType().name()))
                                .content(message.getText())
                                .params(((MyAssistantMessage) message).getParams())
                                .build();
                    }
                    return MessageVO.builder()
                            .type(MessageTypeEnum.valueOf(message.getMessageType().name()))
                            .content(message.getText())
                            .build();
                })
                .collect(Collectors.toList());
    }

    /**
     * 异步更新聊天会话的标题
     *
     * @param sessionId 会话ID，用于标识特定的聊天会话
     * @param title     新的会话标题，如果为空则不进行更新
     * @param userId    用户ID
     */
    @Override
    @Async
    public void update(String sessionId, String title, Long userId) {
        List<ChatSession> list = lambdaQuery()
                .eq(ChatSession::getSessionId, sessionId)
                .eq(ChatSession::getUserId, userId)
                .list();
        if(CollUtils.isEmpty(list)){
            return;
        }
        ChatSession chatSession = list.get(0);
        // 如果聊天会话的标题为空，并且新标题不为空，则更新标题
        if (StrUtil.isEmpty(chatSession.getTitle()) && !StrUtil.isEmpty(title)) {
            chatSession.setTitle(StrUtil.sub(title, 0, 100));
        }
        chatSession.setUpdateTime(LocalDateTime.now());
        //更新
        updateById(chatSession);
    }

    @Override
    public Map<String, List<ChatSessionVO>> queryHistorySession() {
        //1.chat_session表中查询当前用户全部数据，按时间进行分组
        List<ChatSession> chatSessionList = lambdaQuery()
                .eq(ChatSession::getUserId, UserContext.getUser())
                .isNotNull(ChatSession::getTitle)
                .orderByAsc(ChatSession::getUpdateTime)
                .last("LIMIT 30")
                .list();
        if (CollUtils.isEmpty(chatSessionList)){
            return Map.of();
        }
        //2.转为vo
        List<ChatSessionVO> chatSessionVOs = CollStreamUtil.toList(chatSessionList, chatSession -> ChatSessionVO.builder()
                .updateTime(chatSession.getUpdateTime())
                .title(chatSession.getTitle())
                .sessionId(chatSession.getSessionId())
                .build());
        //3.根据更新时间封装到map
        final var TODAY = "当天";
        final var LAST_30_DAYS = "最近30天";
        final var LAST_YEAR = "最近1年";
        final var MORE_THAN_YEAR = "1年以上";

        Map<String, List<ChatSessionVO>> map=new HashMap<>();
        map.put(TODAY, new ArrayList<>());
        map.put(LAST_30_DAYS, new ArrayList<>());
        map.put(LAST_YEAR, new ArrayList<>());
        map.put(MORE_THAN_YEAR, new ArrayList<>());

        LocalDateTime now = LocalDateTime.now();
        for (ChatSessionVO vo : chatSessionVOs) {
            long diffDays = Math.abs(Duration.between(vo.getUpdateTime(), now).toDays());
            String key;
            if (diffDays <= 1) {
                key = TODAY;
            } else if (diffDays <= 30) {
                key = LAST_30_DAYS;
            } else if (diffDays <= 365) {
                key = LAST_YEAR;
            } else {
                key = MORE_THAN_YEAR;
            }
            map.get(key).add(vo);
        }
        return map;
    }

    @Override
    public void deleteHistorySession(String sessionId) {
        //1.删除会话
        ChatSession chatSession = lambdaQuery()
                .eq(ChatSession::getSessionId, sessionId)
                .eq(ChatSession::getUserId, UserContext.getUser())
                .one();
        if(chatSession==null){
            throw new BizIllegalException("该会话记录不存在");
        }
        LambdaQueryWrapper<ChatSession> wrapper = new LambdaQueryWrapper<ChatSession>()
                .eq(ChatSession::getSessionId, sessionId)
                .eq(ChatSession::getUserId, UserContext.getUser());
        remove(wrapper);
        //2.删除Redis中的对话数据(ChatMemory中的数据)
        String conversationId = ChatService.getConversationId(sessionId);
        chatMemory.clear(conversationId);
    }

    @Override
    public void updateTitle(String sessionId, String title) {
        //更新数据
        lambdaUpdate()
                // 设置更新条件, 更新字段为title(最多设置前100个字符)，更新条件为sessionId和userId
                .set(ChatSession::getTitle, StrUtil.sub(title, 0, 100))
                .eq(ChatSession::getSessionId, sessionId)
                .eq(ChatSession::getUserId, UserContext.getUser())
                .update();
    }


}
