package cn.edu.ljcul.live.dto.vo;

import lombok.Data;

@Data
public class AuditLogVO {
    private Long id;
    private Long roomId;
    private Long userId;
    private Long danmakuId;
    private String action;
    private String ruleValue;
    private String reason;
    private String content;
    private String createdAt;
}
