package com.tianji.aigc.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;

@Data
@TableName("chat_record")
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class ChatRecord implements Serializable {
    /**
     * 主键ID
     */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 会话ID（长度32）
     */
    private String conversationId;

    /**
     * 用户ID，默认值0
     */
    private String data;

    /**
     * 创建时间，默认当前时间
     */
    private LocalDateTime createTime;

    /**
     * 更新时间，默认当前时间
     */
    private LocalDateTime updateTime;

    /**
     * 创建人ID
     */
    private Long creater;

    /**
     * 更新人ID
     */
    private Long updater;
}
