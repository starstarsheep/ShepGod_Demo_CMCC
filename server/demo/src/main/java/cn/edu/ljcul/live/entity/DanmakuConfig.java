package cn.edu.ljcul.live.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * roomId = 0 表示全局默认配置；具体直播间配置覆盖全局配置。
 */
@Data
@TableName("danmaku_config")
public class DanmakuConfig {
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    private Long roomId;
    private Integer densityLimit;
    private Integer windowSeconds;
    private Integer paceIntervalMs;
    private Integer overloadThreshold;
    private BigDecimal qualityThreshold;
    private Integer maxLength;
    private String lowQualityAction;
    // 三档阈值：分数低于对应线即进入该档（拦截线 < 复核线 < 折叠线）
    private BigDecimal blockThreshold;
    private BigDecimal reviewThreshold;
    private BigDecimal foldThreshold;
    // 四维扣分权重
    private Integer weightAd;
    private Integer weightRepeat;
    private Integer weightLowQuality;
    private Integer weightSensitive;
    private Integer enableFold;
    private Integer enableSensitiveFilter;
    private Integer enableManualAudit;
    // AI 审核前的准入窗口：窗口内最多放行多少条进入 AI 审核（0 表示不限制）
    private Integer aiWindowSeconds;
    private Integer aiWindowLimit;
    // 实时弹幕列表停留时长（秒），到期后前端自动清除该条 DOM，避免长期占用内存
    private Integer realtimeTtlSeconds;
    // 数据保留天数，0 表示永久保留；每日凌晨自动清理过期数据
    private Integer danmakuRetentionDays;
    private Integer auditRetentionDays;
    private Integer displayDurationMs;
    private Integer maxTracks;
    private BigDecimal opacity;
    private Integer fontSize;
    private Long updatedBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
