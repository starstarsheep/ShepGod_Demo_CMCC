package cn.edu.ljcul.live.engine;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * AI 弹幕审核配置。密钥仅来自环境变量，不写入代码库。
 */
@Data
@Component
@ConfigurationProperties(prefix = "live.ai")
public class AiReviewProperties {

    /** 总开关，默认关闭，灰度时按房间白名单开启 */
    private boolean enabled = false;
    private String baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1";
    private String apiKey = "";
    private String model = "qwen3.8-flash";
    private int timeoutMs = 4000;
    /** 每日最大调用次数，超限自动降级为纯规则审核 */
    private int dailyLimit = 300;
    /** 每房间每秒最大调用数，防止洪峰打爆额度 */
    private int ratePerSecond = 5;
    /** 低于该置信度的 block 不直接拦截，转人工 */
    private double minConfidence = 0.6;
    private long cacheTtlSeconds = 604800;
}
