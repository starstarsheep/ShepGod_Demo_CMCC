package cn.edu.ljcul.live.dto.vo;

import lombok.Data;

import java.math.BigDecimal;

@Data
public class DanmakuConfigVO {
    private Long id;
    private Long roomId;
    private Integer densityLimit;
    private Integer windowSeconds;
    private Integer paceIntervalMs;
    private Integer overloadThreshold;
    private BigDecimal qualityThreshold;
    private Integer maxLength;
    private String lowQualityAction;
    private BigDecimal blockThreshold;
    private BigDecimal reviewThreshold;
    private BigDecimal foldThreshold;
    private Integer weightAd;
    private Integer weightRepeat;
    private Integer weightLowQuality;
    private Integer weightSensitive;
    private Integer enableFold;
    private Integer enableSensitiveFilter;
    private Integer enableManualAudit;
    private Integer aiWindowSeconds;
    private Integer aiWindowLimit;
    private Integer realtimeTtlSeconds;
    private Integer danmakuRetentionDays;
    private Integer auditRetentionDays;
    private Integer displayDurationMs;
    private Integer maxTracks;
    private BigDecimal opacity;
    private Integer fontSize;
    private Long updatedBy;
    private String updatedAt;
}
