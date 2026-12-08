package cn.edu.ljcul.live.service;

import cn.edu.ljcul.live.common.BusinessException;
import cn.edu.ljcul.live.common.ResultCode;
import cn.edu.ljcul.live.config.WebRtcProperties;
import cn.edu.ljcul.live.dto.vo.WhipCredentialsVO;
import cn.edu.ljcul.live.entity.LiveRoom;
import cn.edu.ljcul.live.mapper.LiveRoomMapper;
import cn.edu.ljcul.live.security.SecurityUtils;
import cn.edu.ljcul.live.util.RedisKeys;
import cn.edu.ljcul.live.util.TimeUtil;
import cn.edu.ljcul.live.websocket.DanmakuBroadcaster;
import cn.edu.ljcul.live.websocket.RoomSessionRegistry;
import cn.edu.ljcul.live.websocket.WsMessage;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class WebRtcService {

    private final WebRtcProperties properties;
    private final RoomService roomService;
    private final LiveRoomMapper roomMapper;
    private final StringRedisTemplate redisTemplate;
    private final DanmakuBroadcaster broadcaster;
    private final RoomSessionRegistry sessionRegistry;

    public WhipCredentialsVO credentials(Long roomId) {
        LiveRoom room = roomService.requireRoom(roomId);
        roomService.checkOwner(room);
        if (!properties.isEnabled() || !StringUtils.hasText(properties.getWhipBase())) {
            throw new BusinessException(ResultCode.CONFLICT, "WebRTC 推流未启用，请先配置 SRS_WHIP_BASE");
        }
        String stream = room.getRoomNo();
        try {
            redisTemplate.opsForValue().set(
                    RedisKeys.whipGrant(stream),
                    String.valueOf(SecurityUtils.requireUserId()),
                    Duration.ofSeconds(Math.max(60, properties.getPublishGrantTtlSeconds())));
        } catch (Exception e) {
            log.warn("WHIP 推流凭证写入失败 room={}：{}", roomId, e.getMessage());
            throw new BusinessException(ResultCode.INTERNAL_ERROR, "推流凭证生成失败，请稍后重试");
        }
        WhipCredentialsVO vo = new WhipCredentialsVO();
        vo.setApp(properties.getRtcApp());
        vo.setStream(stream);
        vo.setWhipUrl(properties.whipUrl(stream));
        vo.setExpiresIn(Math.max(60, properties.getPublishGrantTtlSeconds()));
        return vo;
    }

    public boolean onPublish(String app, String stream, String clientId, String hookToken) {
        if (!hookAllowed(hookToken) || !properties.isEnabled()) {
            return false;
        }
        if (!appMatches(app) || !StringUtils.hasText(stream)) {
            return false;
        }
        LiveRoom room = roomByNo(stream);
        if (room == null) {
            log.warn("拒绝未知直播间的推流 stream={}", stream);
            return false;
        }
        String grant = readGrant(stream);
        if (grant == null) {
            log.warn("拒绝未授权的 WHIP 推流 stream={}", stream);
            return false;
        }
        String sessionId = StringUtils.hasText(clientId)
                ? clientId : UUID.randomUUID().toString();
        try {
            redisTemplate.opsForValue().set(RedisKeys.whipSession(stream), sessionId,
                    Duration.ofHours(24));
        } catch (Exception e) {
            log.warn("WHIP 会话写入失败 stream={}：{}", stream, e.getMessage());
        }
        markLive(room);
        log.info("推流已建立 room={} user={}", room.getId(), grant);
        return true;
    }

    public boolean onUnpublish(String app, String stream, String clientId, String hookToken) {
        if (!hookAllowed(hookToken) || !properties.isEnabled()) {
            return false;
        }
        if (!appMatches(app) || !StringUtils.hasText(stream)) {
            return false;
        }
        LiveRoom room = roomByNo(stream);
        if (room == null) {
            return false;
        }
        if (StringUtils.hasText(clientId)) {
            String current = readSession(stream);
            if (current != null && !current.equals(clientId)) {
                log.info("忽略旧推流会话的 on_unpublish stream={} client={}", stream, clientId);
                return true;
            }
        }
        try {
            // 保留推流凭证，允许主播在有效期内断线重连
            redisTemplate.delete(RedisKeys.whipSession(stream));
        } catch (Exception e) {
            log.warn("WHIP 会话清理失败 stream={}：{}", stream, e.getMessage());
        }
        markClosed(room);
        log.info("WHIP 推流已结束 room={}", room.getId());
        return true;
    }

    private void markLive(LiveRoom room) {
        if ("LIVE".equals(room.getStatus())) {
            return;
        }
        room.setStatus("LIVE");
        room.setStartTime(TimeUtil.now());
        room.setEndTime(null);
        room.setUpdatedAt(TimeUtil.now());
        roomMapper.updateById(room);
        broadcaster.publish(WsMessage.of("ROOM_STATUS", room.getId(),
                Map.of("status", "LIVE", "title", room.getTitle())));
    }

    private void markClosed(LiveRoom room) {
        if (!"LIVE".equals(room.getStatus())) {
            return;
        }
        room.setStatus("CLOSED");
        room.setEndTime(TimeUtil.now());
        room.setUpdatedAt(TimeUtil.now());
        roomMapper.updateById(room);
        broadcaster.publish(WsMessage.of("ROOM_STATUS", room.getId(),
                Map.of("status", "CLOSED", "title", room.getTitle())));
        sessionRegistry.closeRoom(room.getId(), "主播已结束直播");
    }

    private LiveRoom roomByNo(String roomNo) {
        return roomMapper.selectOne(new LambdaQueryWrapper<LiveRoom>()
                .eq(LiveRoom::getRoomNo, roomNo)
                .last("LIMIT 1"));
    }

    private String readGrant(String stream) {
        return readKey(RedisKeys.whipGrant(stream), stream);
    }

    private String readSession(String stream) {
        return readKey(RedisKeys.whipSession(stream), stream);
    }

    private String readKey(String key, String stream) {
        try {
            return redisTemplate.opsForValue().get(key);
        } catch (Exception e) {
            log.warn("WHIP 状态查询失败 stream={}：{}", stream, e.getMessage());
            return null;
        }
    }

    private boolean hookAllowed(String hookToken) {
        String expected = properties.getHookToken();
        return StringUtils.hasText(expected) && expected.equals(hookToken);
    }

    private boolean appMatches(String app) {
        return !StringUtils.hasText(properties.getRtcApp())
                || properties.getRtcApp().equals(app);
    }
}
