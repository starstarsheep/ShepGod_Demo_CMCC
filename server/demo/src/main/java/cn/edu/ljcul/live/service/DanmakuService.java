package cn.edu.ljcul.live.service;

import cn.edu.ljcul.live.common.BusinessException;
import cn.edu.ljcul.live.common.ResultCode;
import cn.edu.ljcul.live.dto.request.DanmakuSendRequest;
import cn.edu.ljcul.live.dto.vo.DanmakuVO;
import cn.edu.ljcul.live.engine.DanmakuGovernor;
import cn.edu.ljcul.live.engine.Decision;
import cn.edu.ljcul.live.entity.Danmaku;
import cn.edu.ljcul.live.entity.LiveRoom;
import cn.edu.ljcul.live.entity.SysUser;
import cn.edu.ljcul.live.mapper.DanmakuMapper;
import cn.edu.ljcul.live.mapper.LiveRoomMapper;
import cn.edu.ljcul.live.mapper.SysUserMapper;
import cn.edu.ljcul.live.security.SecurityUtils;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class DanmakuService {

    private final DanmakuMapper danmakuMapper;
    private final SysUserMapper userMapper;
    private final LiveRoomMapper roomMapper;
    private final DanmakuGovernor governor;

    public List<DanmakuVO> history(Long roomId, int limit, Long beforeId) {
        if (roomMapper.selectById(roomId) == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "直播间不存在");
        }
        int size = Math.max(1, Math.min(limit, 200));
        LambdaQueryWrapper<Danmaku> q = new LambdaQueryWrapper<Danmaku>()
                .eq(Danmaku::getRoomId, roomId)
                .eq(Danmaku::getStatus, "APPROVED");
        if (beforeId != null && beforeId > 0) {
            q.lt(Danmaku::getId, beforeId);
        }
        q.orderByDesc(Danmaku::getSentAt)
                .orderByDesc(Danmaku::getId)
                .last("LIMIT " + size);
        List<Danmaku> list = danmakuMapper.selectList(q);
        Set<Long> userIds = list.stream().map(Danmaku::getUserId).collect(Collectors.toSet());
        Map<Long, String> nicknames = userIds.isEmpty() ? Map.of()
                : userMapper.selectBatchIds(userIds).stream()
                .collect(Collectors.toMap(SysUser::getId, SysUser::getNickname));
        return list.stream()
                .map(d -> governor.toVO(d, nicknames.getOrDefault(d.getUserId(), "匿名观众")))
                .toList();
    }

    public DanmakuVO send(Long roomId, DanmakuSendRequest req) {
        Long userId = SecurityUtils.requireUserId();
        LiveRoom room = roomMapper.selectById(roomId);
        if (room == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "直播间不存在");
        }
        if (!"LIVE".equals(room.getStatus())) {
            throw new BusinessException(ResultCode.CONFLICT, "直播间未开播或已结束");
        }
        String nickname = nicknameOf(userId);
        Decision decision = governor.submit(roomId, userId, nickname, req);
        if (!decision.isAccepted()) {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("decision", decision.getAction());
            data.put("rule", decision.getRule() == null ? "" : decision.getRule());
            data.put("ruleValue", decision.getRuleValue() == null ? "" : decision.getRuleValue());
            data.put("retryAfterMs", decision.getRetryAfterMs());
            throw new BusinessException(42201, decision.getMessage(), data);
        }
        return decision.getDanmaku();
    }

    private String nicknameOf(Long userId) {
        SysUser user = userMapper.selectById(userId);
        if (user != null && user.getNickname() != null && !user.getNickname().isBlank()) {
            return user.getNickname();
        }
        String username = SecurityUtils.username();
        return username == null || username.isBlank() ? "匿名观众" : username;
    }
}
