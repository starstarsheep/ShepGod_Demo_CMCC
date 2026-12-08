package cn.edu.ljcul.live.websocket;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class DanmakuBroadcaster {

    private final String instanceId = UUID.randomUUID().toString();

    private final RoomSessionRegistry registry;
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    @Value("${live.danmaku.pubsub-channel:live:pubsub:danmaku}")
    private String pubSubChannel;

    public void publish(WsMessage message) {
        message.setSource(instanceId);
        // 本实例会话立即收到，避免经由 Redis 带来的额外往返
        registry.broadcast(message.getRoomId(), message);
        try {
            redisTemplate.convertAndSend(pubSubChannel,
                    objectMapper.writeValueAsString(message));
        } catch (Exception e) {
            log.warn("Redis 广播失败（本实例已推送）：{}", e.getMessage());
        }
    }

    /** 供订阅者调用：忽略本实例自己发出的消息，避免重复渲染 */
    public void onRemote(byte[] body) {
        try {
            WsMessage message = objectMapper.readValue(
                    new String(body, StandardCharsets.UTF_8), WsMessage.class);
            if (instanceId.equals(message.getSource())) {
                return;
            }
            if (message.getRoomId() != null) {
                registry.broadcast(message.getRoomId(), message);
            }
        } catch (Exception e) {
            log.warn("Redis 订阅消息解析失败：{}", e.getMessage());
        }
    }
}
