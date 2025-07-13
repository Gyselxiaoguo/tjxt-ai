package com.tianji.aigc.memory.jdbc;

import cn.hutool.core.collection.CollStreamUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.tianji.aigc.entity.ChatRecord;
import com.tianji.aigc.memory.MessageUtil;
import com.tianji.aigc.memory.MyChatMemoryRepository;
import com.tianji.aigc.service.IChatRecordService;
import com.tianji.common.utils.Convert;
import jakarta.annotation.Resource;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.memory.ChatMemoryRepository;
import org.springframework.ai.chat.messages.Message;

import java.util.List;


public class JdbcChatMemoryRepository implements ChatMemoryRepository, MyChatMemoryRepository {
    @Resource
    private IChatRecordService chatRecordService;
    @Override
    public List<String> findConversationIds() {
        List<ChatRecord> chatRecordList = chatRecordService.lambdaQuery()
                .select(ChatRecord::getConversationId)
                .list();
        return chatRecordList.stream().map(ChatRecord::getConversationId).toList();
    }

    @Override
    public List<Message> findByConversationId(String conversationId) {
        List<ChatRecord> chatRecordList = chatRecordService.lambdaQuery()
                .eq(ChatRecord::getConversationId, conversationId)
                .orderByAsc(ChatRecord::getCreateTime)
                .list();
        return chatRecordList.stream().map(chatRecord -> MessageUtil.toMessage(chatRecord.getData())).toList();
    }

    @Override
    public void saveAll(String conversationId, List<Message> messages) {
        //删除原有数据
        deleteByConversationId(conversationId);
        //通过对话获得用户id
        Long userId = Long.valueOf(StrUtil.subBefore(conversationId, "_", true));
        //批量保存数据到数据库
        List<ChatRecord> list = CollStreamUtil.toList(messages, message -> ChatRecord.builder()
                .data(MessageUtil.toJson(message))
                .conversationId(conversationId)
                .creater(userId)
                .updater(userId)
                .build());
        chatRecordService.saveBatch(list);
    }

    @Override
    public void deleteByConversationId(String conversationId) {
        LambdaQueryWrapper<ChatRecord> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ChatRecord::getConversationId,conversationId);
        chatRecordService.remove(wrapper);
    }

    @Override
    public void optimization(String conversationId) {
        //TODO
    }
}
