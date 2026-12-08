package cn.edu.ljcul.live.controller;

import cn.edu.ljcul.live.service.WebRtcService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/srs/hooks")
@RequiredArgsConstructor
public class SrsHookController {

    private final WebRtcService webRtcService;

    @PostMapping("/on-publish")
    public Map<String, Object> onPublish(@RequestBody(required = false) Map<String, Object> body,
                                         @RequestParam(value = "token", required = false) String token,
                                         @RequestHeader(value = "X-SRS-Hook-Token", required = false) String headerToken) {
        boolean accepted = webRtcService.onPublish(
                text(body, "app"), text(body, "stream"), text(body, "client_id"),
                hookToken(token, headerToken));
        return accepted ? Map.of("code", 0) : Map.of("code", 1);
    }

    @PostMapping("/on-unpublish")
    public Map<String, Object> onUnpublish(@RequestBody(required = false) Map<String, Object> body,
                                           @RequestParam(value = "token", required = false) String token,
                                           @RequestHeader(value = "X-SRS-Hook-Token", required = false) String headerToken) {
        boolean accepted = webRtcService.onUnpublish(
                text(body, "app"), text(body, "stream"), text(body, "client_id"),
                hookToken(token, headerToken));
        return accepted ? Map.of("code", 0) : Map.of("code", 1);
    }

    private String hookToken(String token, String headerToken) {
        return headerToken != null ? headerToken : token;
    }

    private String text(Map<String, Object> body, String key) {
        if (body == null) {
            return null;
        }
        Object value = body.get(key);
        return value == null ? null : String.valueOf(value);
    }
}
