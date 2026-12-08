package cn.edu.ljcul.live.service;

import cn.edu.ljcul.live.common.BusinessException;
import cn.edu.ljcul.live.common.PageResult;
import cn.edu.ljcul.live.common.ResultCode;
import cn.edu.ljcul.live.config.WebRtcProperties;
import cn.edu.ljcul.live.dto.request.RoomRequest;
import cn.edu.ljcul.live.dto.vo.RoomVO;
import cn.edu.ljcul.live.entity.LiveRoom;
import cn.edu.ljcul.live.entity.RoomVisit;
import cn.edu.ljcul.live.entity.SysUser;
import cn.edu.ljcul.live.mapper.LiveRoomMapper;
import cn.edu.ljcul.live.mapper.RoomVisitMapper;
import cn.edu.ljcul.live.mapper.SysUserMapper;
import cn.edu.ljcul.live.security.SecurityUtils;
import cn.edu.ljcul.live.util.TimeUtil;
import cn.edu.ljcul.live.websocket.DanmakuBroadcaster;
import cn.edu.ljcul.live.websocket.OnlineCounter;
import cn.edu.ljcul.live.websocket.RoomSessionRegistry;
import cn.edu.ljcul.live.websocket.WsMessage;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class RoomService {

    private final LiveRoomMapper roomMapper;
    private final SysUserMapper userMapper;
    private final RoomVisitMapper visitMapper;
    private final WebRtcProperties webRtcProperties;
    private final OnlineCounter onlineCounter;
    private final DanmakuBroadcaster broadcaster;
    private final RoomSessionRegistry sessionRegistry;

    @Value("${live.stream.hls-play-base}")
    private String hlsPlayBase;

    public PageResult<RoomVO> list(int page, int size, String status, String category,
                                   String keyword, String sort, Long streamerId) {
        LambdaQueryWrapper<LiveRoom> q = new LambdaQueryWrapper<LiveRoom>();
        if (StringUtils.hasText(status) && !"ALL".equalsIgnoreCase(status)) {
            q.eq(LiveRoom::getStatus, status);
        }
        if (StringUtils.hasText(category) && !"全部".equals(category)) {
            q.eq(LiveRoom::getCategory, category);
        }
        if (streamerId != null) {
            q.eq(LiveRoom::getStreamerId, streamerId);
        }
        if (StringUtils.hasText(keyword)) {
            q.and(w -> w.like(LiveRoom::getTitle, keyword)
                    .or().like(LiveRoom::getRoomNo, keyword));
        }
        q.last(orderClause(sort));
        IPage<LiveRoom> result = roomMapper.selectPage(
                new Page<>(Math.max(1, page), Math.max(1, Math.min(size, 100))), q);
        return PageResult.of(toVOList(result.getRecords()), result.getTotal(),
                result.getCurrent(), result.getSize());
    }

    public List<Map<String, Object>> categories() {
        return roomMapper.categoryStats();
    }

    public List<RoomVO> history(int limit) {
        Long uid = SecurityUtils.requireUserId();
        int size = Math.max(1, Math.min(limit, 50));
        List<RoomVisit> visits = visitMapper.selectList(new LambdaQueryWrapper<RoomVisit>()
                .eq(RoomVisit::getUserId, uid)
                .orderByDesc(RoomVisit::getJoinTime)
                .last("LIMIT " + (size * 5)));
        if (visits.isEmpty()) {
            return List.of();
        }
        Map<Long, String> lastVisit = new LinkedHashMap<>();
        for (RoomVisit visit : visits) {
            if (visit.getRoomId() == null) {
                continue;
            }
            lastVisit.putIfAbsent(visit.getRoomId(), TimeUtil.fmt(visit.getJoinTime()));
            if (lastVisit.size() >= size) {
                break;
            }
        }
        if (lastVisit.isEmpty()) {
            return List.of();
        }
        Map<Long, LiveRoom> roomById = roomMapper.selectBatchIds(lastVisit.keySet()).stream()
                .collect(Collectors.toMap(LiveRoom::getId, r -> r));
        List<RoomVO> result = new ArrayList<>();
        for (Map.Entry<Long, String> entry : lastVisit.entrySet()) {
            LiveRoom room = roomById.get(entry.getKey());
            if (room != null) {
                RoomVO vo = toVO(room);
                vo.setLastVisitTime(entry.getValue());
                result.add(vo);
            }
        }
        return result;
    }

    private String orderClause(String sort) {
        String head = "ORDER BY CASE WHEN status = 'LIVE' THEN 0 ELSE 1 END, ";
        return switch (sort == null ? "" : sort.toLowerCase(Locale.ROOT)) {
            case "hot" -> head + "like_count DESC, view_count DESC, created_at DESC";
            case "view" -> head + "view_count DESC, created_at DESC";
            default -> head + "created_at DESC";
        };
    }

    public RoomVO detail(Long id) {
        return toVO(requireRoom(id));
    }

    @Transactional(rollbackFor = Exception.class)
    public RoomVO create(RoomRequest req, Long streamerId) {
        if (!SecurityUtils.isStreamer()) {
            throw new BusinessException(ResultCode.FORBIDDEN, "仅主播或管理员可创建直播间");
        }
        LiveRoom room = new LiveRoom();
        // 房间号必须唯一（表上有 uk_room_no）：先用一个唯一占位值插入，
        // 拿到自增 ID 后再回填正式房间号，彻底避免时间戳取模的碰撞。
        // room_no 列长度 32，占位值必须控制在 32 字符以内
        room.setRoomNo("TMP" + UUID.randomUUID().toString().replace("-", "").substring(0, 20));
        room.setTitle(req.getTitle());
        room.setDescription(req.getDescription());
        room.setCategory(StringUtils.hasText(req.getCategory()) ? req.getCategory() : "其他");
        room.setCoverUrl(req.getCoverUrl());
        room.setPlayUrl(req.getPlayUrl());
        room.setStreamerId(streamerId);
        room.setStreamKey(UUID.randomUUID().toString().replace("-", ""));
        room.setStatus("OFFLINE");
        room.setOnlineCount(0);
        room.setLikeCount(0L);
        room.setViewCount(0L);
        room.setDeleted(0);
        room.setCreatedAt(TimeUtil.now());
        room.setUpdatedAt(TimeUtil.now());
        roomMapper.insert(room);
        room.setRoomNo("ROOM" + room.getId());
        roomMapper.updateById(room);
        return toVO(room);
    }

    public RoomVO update(Long id, RoomRequest req) {
        LiveRoom room = requireRoom(id);
        checkOwner(room);
        room.setTitle(req.getTitle());
        room.setDescription(req.getDescription());
        if (StringUtils.hasText(req.getCategory())) {
            room.setCategory(req.getCategory());
        }
        room.setCoverUrl(req.getCoverUrl());
        room.setPlayUrl(req.getPlayUrl());
        room.setUpdatedAt(TimeUtil.now());
        roomMapper.updateById(room);
        return detail(id);
    }

    public RoomVO open(Long id) {
        LiveRoom room = requireRoom(id);
        checkOwner(room);
        // WHIP 回调可能已把房间置为 LIVE，这里保持幂等，避免前端兜底调用报错
        if ("LIVE".equals(room.getStatus())) {
            return toVO(room);
        }
        room.setStatus("LIVE");
        room.setStartTime(TimeUtil.now());
        room.setEndTime(null);
        room.setUpdatedAt(TimeUtil.now());
        roomMapper.updateById(room);
        broadcastStatus(room, "LIVE");
        return detail(id);
    }

    public RoomVO close(Long id) {
        LiveRoom room = requireRoom(id);
        checkOwner(room);
        room.setStatus("CLOSED");
        room.setEndTime(TimeUtil.now());
        room.setUpdatedAt(TimeUtil.now());
        roomMapper.updateById(room);
        broadcastStatus(room, "CLOSED");
        sessionRegistry.closeRoom(id, "主播已结束直播");
        return detail(id);
    }

    public void delete(Long id) {
        SecurityUtils.requireAdmin();
        requireRoom(id);
        roomMapper.deleteById(id);
    }

    public List<RoomVO> my() {
        Long uid = SecurityUtils.requireUserId();
        return toVOList(roomMapper.selectList(new LambdaQueryWrapper<LiveRoom>()
                .eq(LiveRoom::getStreamerId, uid)
                .orderByDesc(LiveRoom::getCreatedAt)));
    }

    public Map<String, Object> online(Long id) {
        requireRoom(id);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("roomId", id);
        data.put("onlineCount", onlineCounter.count(id));
        data.put("updatedAt", TimeUtil.fmt(TimeUtil.now()));
        return data;
    }

    public LiveRoom requireRoom(Long id) {
        LiveRoom room = roomMapper.selectById(id);
        if (room == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "直播间不存在");
        }
        return room;
    }

    public void checkOwner(LiveRoom room) {
        Long uid = SecurityUtils.userId();
        if (!SecurityUtils.isAdmin() && (uid == null || !uid.equals(room.getStreamerId()))) {
            throw new BusinessException(ResultCode.FORBIDDEN, "只能操作自己的直播间");
        }
    }

    private void broadcastStatus(LiveRoom room, String status) {
        broadcaster.publish(WsMessage.of("ROOM_STATUS", room.getId(),
                Map.of("status", status, "title", room.getTitle())));
    }

    public RoomVO toVO(LiveRoom room) {
        SysUser streamer = userMapper.selectById(room.getStreamerId());
        return toVO(room, streamer == null ? "未知主播" : streamer.getNickname());
    }

    public List<RoomVO> toVOList(List<LiveRoom> rooms) {
        if (rooms == null || rooms.isEmpty()) {
            return List.of();
        }
        Set<Long> streamerIds = rooms.stream().map(LiveRoom::getStreamerId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, String> nicknames = streamerIds.isEmpty() ? Map.of()
                : userMapper.selectBatchIds(streamerIds).stream()
                .collect(Collectors.toMap(SysUser::getId, SysUser::getNickname));
        return rooms.stream()
                .map(r -> toVO(r, nicknames.getOrDefault(r.getStreamerId(), "未知主播")))
                .toList();
    }

    private RoomVO toVO(LiveRoom room, String streamerName) {
        RoomVO vo = new RoomVO();
        vo.setId(room.getId());
        vo.setRoomNo(room.getRoomNo());
        vo.setTitle(room.getTitle());
        vo.setCoverUrl(room.getCoverUrl());
        vo.setDescription(room.getDescription());
        vo.setCategory(room.getCategory());
        vo.setStreamerId(room.getStreamerId());
        vo.setStreamerName(streamerName);
        vo.setStatus(room.getStatus());
        vo.setOnlineCount(onlineCounter.count(room.getId()));
        vo.setLikeCount(room.getLikeCount() == null ? 0L : room.getLikeCount());
        vo.setViewCount(room.getViewCount() == null ? 0L : room.getViewCount());
        vo.setPlayUrl(room.getPlayUrl());
        vo.setPlayUrlHls(hlsPlayBase + "/" + room.getRoomNo() + ".m3u8");
        if (webRtcProperties.isEnabled()) {
            vo.setPlayUrlWhep(webRtcProperties.whepUrl(room.getRoomNo()));
        }
        vo.setStartTime(TimeUtil.fmt(room.getStartTime()));
        vo.setEndTime(TimeUtil.fmt(room.getEndTime()));
        return vo;
    }
}
