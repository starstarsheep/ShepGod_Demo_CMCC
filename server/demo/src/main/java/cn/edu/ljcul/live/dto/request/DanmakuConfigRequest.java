package cn.edu.ljcul.live.dto.request;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 弹幕参数热更新请求。所有字段可选，未传字段保持原值。
 */
@Data
public class DanmakuConfigRequest {
    @Min(value = 0, message = "roomId 不能为负数")
    private Long roomId = 0L;

    @Min(value = 1, message = "密度上限至少为 1")
    @Max(value = 10000, message = "密度上限过大")
    private Integer densityLimit;

    @Min(value = 1, message = "统计窗口至少 1 秒")
    @Max(value = 300, message = "统计窗口不能超过 300 秒")
    private Integer windowSeconds;

    @Min(value = 1, message = "发送间隔至少 1 毫秒")
    @Max(value = 60000, message = "发送间隔不能超过 60000 毫秒")
    private Integer paceIntervalMs;

    @Min(value = 1, message = "过载阈值至少为 1")
    @Max(value = 100000, message = "过载阈值过大")
    private Integer overloadThreshold;

    @DecimalMin(value = "0.0", message = "质量阈值不能小于 0")
    @DecimalMax(value = "100.0", message = "质量阈值不能大于 100")
    private BigDecimal qualityThreshold;

    @Min(value = 1, message = "最大长度至少为 1")
    @Max(value = 200, message = "最大长度不能超过 200")
    private Integer maxLength;

    @Pattern(regexp = "^(REVIEW|DROP)$", message = "低质量处置只能是 REVIEW 或 DROP")
    private String lowQualityAction;

    @DecimalMin(value = "0.0", message = "拦截阈值不能小于 0")
    @DecimalMax(value = "100.0", message = "拦截阈值不能大于 100")
    private BigDecimal blockThreshold;

    @DecimalMin(value = "0.0", message = "复核阈值不能小于 0")
    @DecimalMax(value = "100.0", message = "复核阈值不能大于 100")
    private BigDecimal reviewThreshold;

    @DecimalMin(value = "0.0", message = "折叠阈值不能小于 0")
    @DecimalMax(value = "100.0", message = "折叠阈值不能大于 100")
    private BigDecimal foldThreshold;

    @Min(value = 0, message = "广告权重不能小于 0")
    @Max(value = 100, message = "广告权重不能大于 100")
    private Integer weightAd;

    @Min(value = 0, message = "重复权重不能小于 0")
    @Max(value = 100, message = "重复权重不能大于 100")
    private Integer weightRepeat;

    @Min(value = 0, message = "低质权重不能小于 0")
    @Max(value = 100, message = "低质权重不能大于 100")
    private Integer weightLowQuality;

    @Min(value = 0, message = "敏感词权重不能小于 0")
    @Max(value = 100, message = "敏感词权重不能大于 100")
    private Integer weightSensitive;

    @Min(value = 0, message = "开关只能为 0 或 1")
    @Max(value = 1, message = "开关只能为 0 或 1")
    private Integer enableFold;

    @Min(value = 0, message = "开关只能为 0 或 1")
    @Max(value = 1, message = "开关只能为 0 或 1")
    private Integer enableSensitiveFilter;

    @Min(value = 0, message = "开关只能为 0 或 1")
    @Max(value = 1, message = "开关只能为 0 或 1")
    private Integer enableManualAudit;

    @Min(value = 0, message = "AI 审核窗口不能小于 0")
    @Max(value = 600, message = "AI 审核窗口不能超过 600 秒")
    private Integer aiWindowSeconds;

    @Min(value = 0, message = "AI 审核窗口条数不能小于 0")
    @Max(value = 10000, message = "AI 审核窗口条数过大")
    private Integer aiWindowLimit;

    @Min(value = 1, message = "实时弹幕停留时长至少 1 秒")
    @Max(value = 60, message = "实时弹幕停留时长不能超过 60 秒")
    private Integer realtimeTtlSeconds;

    @Min(value = 0, message = "弹幕保留天数不能小于 0")
    @Max(value = 3650, message = "弹幕保留天数不能超过 3650 天")
    private Integer danmakuRetentionDays;

    @Min(value = 0, message = "审计保留天数不能小于 0")
    @Max(value = 3650, message = "审计保留天数不能超过 3650 天")
    private Integer auditRetentionDays;

    @Min(value = 500, message = "显示时长至少 500 毫秒")
    @Max(value = 60000, message = "显示时长不能超过 60000 毫秒")
    private Integer displayDurationMs;

    @Min(value = 1, message = "轨道数至少为 1")
    @Max(value = 64, message = "轨道数不能超过 64")
    private Integer maxTracks;

    @DecimalMin(value = "0.0", message = "不透明度不能小于 0")
    @DecimalMax(value = "1.0", message = "不透明度不能大于 1")
    private BigDecimal opacity;

    @Min(value = 8, message = "字号不能小于 8")
    @Max(value = 72, message = "字号不能大于 72")
    private Integer fontSize;
}
