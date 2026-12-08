package cn.edu.ljcul.live.dto.vo;

import lombok.Data;

import java.math.BigDecimal;

@Data
public class DanmakuVO {
    private Long id;
    private Long roomId;
    private Long userId;
    private String nickname;
    private String content;
    private String color;
    private Integer fontSize;
    private Integer mode;
    private BigDecimal qualityScore;
    private Boolean folded;
    private String status;
    private String sentAt;
}
