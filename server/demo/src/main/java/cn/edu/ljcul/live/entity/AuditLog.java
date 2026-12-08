package cn.edu.ljcul.live.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("audit_log")
public class AuditLog {
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    private Long roomId;
    private Long userId;
    private Long danmakuId;
    private String action;
    private String ruleValue;
    private String reason;
    private String content;
    private LocalDateTime createdAt;
}
