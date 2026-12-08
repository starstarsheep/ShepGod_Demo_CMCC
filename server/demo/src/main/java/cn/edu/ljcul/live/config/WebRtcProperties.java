package cn.edu.ljcul.live.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

@Data
@Component
@ConfigurationProperties(prefix = "live.webrtc")
public class WebRtcProperties {

    private boolean enabled = false;
    private String rtcApp = "live";
    private String whipBase;
    private String whepBase;
    private String hookToken;
    private int publishGrantTtlSeconds = 3600;

    public String whipUrl(String stream) {
        return buildUrl(whipBase, stream);
    }

    public String whepUrl(String stream) {
        return buildUrl(whepBase, stream);
    }

    private String buildUrl(String base, String stream) {
        if (base == null || base.isBlank() || stream == null || stream.isBlank()) {
            return null;
        }
        String normalized = base.endsWith("/") ? base : base + "/";
        String separator = normalized.contains("?") ? "&" : "?";
        return normalized + separator
                + "app=" + encode(rtcApp)
                + "&stream=" + encode(stream);
    }

    private String encode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }
}
