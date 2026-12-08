package cn.edu.ljcul.live.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("danmaku")
public class Danmaku {
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    private Long roomId;
    private Long userId;
    private String content;
    private String rawContent;
    private String color;
    private Integer fontSize;
    private Integer mode;
    private String status;
    private Integer folded;
    private BigDecimal qualityScore;
    private String rejectReason;
    private LocalDateTime sentAt;
    private LocalDateTime createdAt;
}
