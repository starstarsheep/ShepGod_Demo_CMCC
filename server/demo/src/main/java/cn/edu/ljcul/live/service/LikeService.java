package cn.edu.ljcul.live.service;

import cn.edu.ljcul.live.common.BusinessException;
import cn.edu.ljcul.live.common.ResultCode;
import cn.edu.ljcul.live.entity.LiveRoom;
import cn.edu.ljcul.live.mapper.LiveRoomMapper;
import cn.edu.ljcul.live.util.RedisKeys;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class LikeService {

    private static final long LIKE_PACE_MS = 200L;

    private final LiveRoomMapper roomMapper;
    private final StringRedisTemplate redisTemplate;

    public long like(Long roomId, Long userId, int amount) {
        LiveRoom room = roomMapper.selectById(roomId);
        if (room == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "直播间不存在");
        }
        if (!"LIVE".equals(room.getStatus())) {
            throw new BusinessException(ResultCode.CONFLICT, "直播间未开播或已结束");
        }
        if (!acquirePace(roomId, userId)) {
            throw new BusinessException(ResultCode.RATE_LIMITED, "点赞过于频繁，请稍后再试");
        }
        int a = Math.max(1, Math.min(amount, 100));
        // 点赞只用于展示和累计总数，不再按次落库，避免高频点击占用数据库与内存
        roomMapper.increaseLikeCount(roomId, a);
        Long total = roomMapper.selectLikeCount(roomId);
        return total == null ? a : total;
    }

    public long userLikes(Long roomId, Long userId) {
        // 不再按用户记录点赞明细，个人点赞数固定返回 0
        return 0L;
    }

    public Map<String, Object> count(Long roomId) {
        LiveRoom room = roomMapper.selectById(roomId);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("roomId", roomId);
        data.put("likeCount", room == null || room.getLikeCount() == null ? 0L : room.getLikeCount());
        return data;
    }

    private boolean acquirePace(Long roomId, Long userId) {
        try {
            return Boolean.TRUE.equals(redisTemplate.opsForValue().setIfAbsent(
                    RedisKeys.likePace(roomId, userId), "1", Duration.ofMillis(LIKE_PACE_MS)));
        } catch (Exception e) {
            log.warn("点赞节奏限制查询失败，按放行处理：{}", e.getMessage());
            return true;
        }
    }
}
