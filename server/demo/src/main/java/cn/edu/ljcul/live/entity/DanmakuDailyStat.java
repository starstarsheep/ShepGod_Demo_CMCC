package cn.edu.ljcul.live.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 弹幕通过数量按房间、日期聚合，用于在只保留计数的前提下支撑统计。
 */
@Data
@TableName("danmaku_daily_stat")
public class DanmakuDailyStat {
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    private Long roomId;
    private LocalDate statDate;
    private Long approvedCount;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
