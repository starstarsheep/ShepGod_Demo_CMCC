package cn.edu.ljcul.live.service;

import cn.edu.ljcul.live.common.BusinessException;
import cn.edu.ljcul.live.common.PageResult;
import cn.edu.ljcul.live.common.ResultCode;
import cn.edu.ljcul.live.dto.request.RejectRequest;
import cn.edu.ljcul.live.dto.request.SensitiveWordRequest;
import cn.edu.ljcul.live.dto.vo.AuditLogVO;
import cn.edu.ljcul.live.dto.vo.DanmakuVO;
import cn.edu.ljcul.live.dto.vo.RoomVO;
import cn.edu.ljcul.live.dto.vo.SensitiveWordVO;
import cn.edu.ljcul.live.dto.vo.UserVO;
import cn.edu.ljcul.live.engine.DanmakuGovernor;
import cn.edu.ljcul.live.engine.SensitiveWordFilter;
import cn.edu.ljcul.live.entity.*;
import cn.edu.ljcul.live.mapper.*;
import cn.edu.ljcul.live.security.SecurityUtils;
import cn.edu.ljcul.live.util.TimeUtil;
import cn.edu.ljcul.live.websocket.DanmakuBroadcaster;
import cn.edu.ljcul.live.websocket.RoomSessionRegistry;
import cn.edu.ljcul.live.websocket.WsMessage;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AdminService {

    private final SysUserMapper userMapper;
    private final LiveRoomMapper roomMapper;
    private final DanmakuMapper danmakuMapper;
    private final DanmakuDailyStatMapper dailyStatMapper;
    private final SensitiveWordMapper wordMapper;
    private final AuditLogMapper auditLogMapper;
    private final AuthService authService;
    private final RoomService roomService;
    private final SensitiveWordFilter sensitiveWordFilter;
    private final DanmakuGovernor governor;
    private final DanmakuBroadcaster broadcaster;
    private final RoomSessionRegistry sessionRegistry;

    public PageResult<UserVO> users(int page, int size, String keyword, String role) {
        LambdaQueryWrapper<SysUser> q = new LambdaQueryWrapper<SysUser>();
        if (StringUtils.hasText(keyword)) {
            q.and(w -> w.like(SysUser::getUsername, keyword).or().like(SysUser::getNickname, keyword));
        }
        if (StringUtils.hasText(role)) {
            q.eq(SysUser::getRole, role);
        }
        q.orderByDesc(SysUser::getCreatedAt);
        IPage<SysUser> p = userMapper.selectPage(new Page<>(pageParam(page), sizeParam(size, 100)), q);
        return PageResult.of(p.getRecords().stream().map(authService::toVO).toList(),
                p.getTotal(), p.getCurrent(), p.getSize());
    }

    public void updateUserStatus(Long id, Integer status) {
        SysUser u = requireUser(id);
        if ("ADMIN".equalsIgnoreCase(u.getRole())) {
            throw new BusinessException(ResultCode.FORBIDDEN, "系统唯一管理员不可禁用");
        }
        int value = status == null ? 1 : status;
        if (value != 0 && value != 1) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "状态只能是 0（禁用）或 1（正常）");
        }
        u.setStatus(value);
        u.setUpdatedAt(TimeUtil.now());
        userMapper.updateById(u);
        if (value == 0) {
            // 立即吊销该用户已签发的全部 token，避免禁用后仍可操作
            authService.invalidateTokens(id);
        }
    }

    public void updateUserRole(Long id, String role) {
        SysUser u = requireUser(id);
        // 系统唯一管理员由初始化流程固定创建，禁止通过接口提权出第二个管理员或将其降级
        if ("ADMIN".equalsIgnoreCase(role) || "ADMIN".equalsIgnoreCase(u.getRole())) {
            throw new BusinessException(ResultCode.FORBIDDEN, "系统唯一管理员角色不可变更");
        }
        if (!List.of("USER", "STREAMER").contains(role)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "非法角色");
        }
        u.setRole(role);
        u.setUpdatedAt(TimeUtil.now());
        userMapper.updateById(u);
        // 角色的鉴权来源已是数据库，旧 token 会自动按新角色判权，无需强制重新登录
    }

    @Transactional
    public void deleteUser(Long id) {
        SysUser u = requireUser(id);
        Long operator = SecurityUtils.userId();
        if (Objects.equals(id, operator)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "不能删除当前登录账号");
        }
        if ("ADMIN".equalsIgnoreCase(u.getRole())) {
            throw new BusinessException(ResultCode.FORBIDDEN, "系统管理员不可删除");
        }
        // 先关闭并逻辑删除其名下直播间，避免留下无主的直播入口
        List<LiveRoom> rooms = roomMapper.selectList(
                new LambdaQueryWrapper<LiveRoom>().eq(LiveRoom::getStreamerId, id));
        for (LiveRoom room : rooms) {
            if ("LIVE".equals(room.getStatus())) {
                room.setStatus("CLOSED");
                room.setEndTime(TimeUtil.now());
                room.setUpdatedAt(TimeUtil.now());
                roomMapper.updateById(room);
                broadcaster.publish(WsMessage.of("ROOM_STATUS", room.getId(),
                        Map.of("status", "CLOSED", "title", room.getTitle())));
                sessionRegistry.closeRoom(room.getId(), "主播账号已被删除");
            }
            roomMapper.deleteById(room.getId());
        }
        userMapper.deleteById(id);
        // 立即失效已签发的 token，避免删除后仍能访问
        authService.invalidateTokens(id);

        AuditLog entry = new AuditLog();
        entry.setUserId(operator);
        entry.setAction("USER_DELETE");
        entry.setRuleValue("userId=" + id);
        String reason = "删除用户 " + u.getUsername() + "（ID " + id + "），关联直播间 " + rooms.size() + " 个";
        entry.setReason(reason.length() > 255 ? reason.substring(0, 255) : reason);
        entry.setCreatedAt(TimeUtil.now());
        try {
            auditLogMapper.insert(entry);
        } catch (Exception ignored) {
            // 审计失败不影响删除结果
        }
    }

    public PageResult<RoomVO> rooms(int page, int size, String status) {
        LambdaQueryWrapper<LiveRoom> q = new LambdaQueryWrapper<LiveRoom>();
        if (StringUtils.hasText(status) && !"ALL".equalsIgnoreCase(status)) {
            q.eq(LiveRoom::getStatus, status);
        }
        q.orderByDesc(LiveRoom::getCreatedAt);
        IPage<LiveRoom> p = roomMapper.selectPage(new Page<>(pageParam(page), sizeParam(size, 100)), q);
        return PageResult.of(roomService.toVOList(p.getRecords()),
                p.getTotal(), p.getCurrent(), p.getSize());
    }

    public void forceClose(Long id) {
        LiveRoom room = roomService.requireRoom(id);
        room.setStatus("CLOSED");
        room.setEndTime(TimeUtil.now());
        room.setUpdatedAt(TimeUtil.now());
        roomMapper.updateById(room);
        broadcaster.publish(WsMessage.of("ROOM_STATUS", id,
                Map.of("status", "CLOSED", "title", room.getTitle())));
        sessionRegistry.closeRoom(id, "直播间已被管理员关闭");
    }

    public void deleteRoom(Long id) {
        roomService.requireRoom(id);
        roomMapper.deleteById(id);
        sessionRegistry.closeRoom(id, "直播间已被删除");
    }

    public PageResult<DanmakuVO> danmakuList(int page, int size, String status,
                                             Long roomId, String keyword) {
        LambdaQueryWrapper<Danmaku> q = new LambdaQueryWrapper<Danmaku>();
        if (StringUtils.hasText(status)) {
            q.eq(Danmaku::getStatus, status);
        }
        if (roomId != null) {
            q.eq(Danmaku::getRoomId, roomId);
        }
        if (StringUtils.hasText(keyword)) {
            q.like(Danmaku::getContent, keyword);
        }
        q.orderByDesc(Danmaku::getSentAt);
        IPage<Danmaku> p = danmakuMapper.selectPage(new Page<>(pageParam(page), sizeParam(size, 100)), q);
        List<Danmaku> records = p.getRecords();
        Set<Long> userIds = records.stream().map(Danmaku::getUserId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, String> nicknames = userIds.isEmpty() ? Map.of()
                : userMapper.selectBatchIds(userIds).stream()
                .collect(Collectors.toMap(SysUser::getId, SysUser::getNickname));
        return PageResult.of(records.stream()
                        .map(d -> governor.toVO(d,
                                nicknames.getOrDefault(d.getUserId(), "匿名观众"))).toList(),
                p.getTotal(), p.getCurrent(), p.getSize());
    }

    public DanmakuVO approve(Long id) {
        Danmaku d = requireDanmaku(id);
        String previous = d.getStatus();
        d.setStatus("APPROVED");
        d.setRejectReason(null);
        if (!"APPROVED".equals(previous)) {
            try {
                dailyStatMapper.addApproved(d.getRoomId(),
                        d.getSentAt() == null ? java.time.LocalDate.now() : d.getSentAt().toLocalDate(), 1L);
            } catch (Exception ignored) {
                // 统计失败不影响审核结果
            }
        }
        governor.writeLog(d.getRoomId(), d.getUserId(), d.getId(), "MANUAL_APPROVE",
                "", "管理员审核通过", null);
        DanmakuVO vo = governor.toVO(d, nicknameOf(d.getUserId()));
        // 仅首次从未通过状态转为 APPROVED 时广播，避免重复审核造成弹幕重复展示
        if (!"APPROVED".equals(previous)) {
            broadcaster.publish(WsMessage.of("DANMAKU", d.getRoomId(), vo));
            notifyResult(d, "APPROVED", "");
        }
        // 审核结束后不保留弹幕内容，仅保留聚合数量
        danmakuMapper.deleteById(id);
        return vo;
    }

    public void reject(Long id, RejectRequest req) {
        Danmaku d = requireDanmaku(id);
        String reason = req == null || !StringUtils.hasText(req.getReason())
                ? "内容不符合平台规范" : req.getReason();
        governor.writeLog(d.getRoomId(), d.getUserId(), d.getId(), "MANUAL_REJECT",
                "", reason, null);
        notifyResult(d, "REJECTED", reason);
        danmakuMapper.deleteById(id);
    }

    public void deleteDanmaku(Long id) {
        Danmaku d = requireDanmaku(id);
        governor.writeLog(d.getRoomId(), d.getUserId(), d.getId(), "MANUAL_DELETE",
                "", "管理员删除弹幕", null);
        danmakuMapper.deleteById(id);
    }

    public PageResult<SensitiveWordVO> words(int page, int size, String keyword) {
        LambdaQueryWrapper<SensitiveWord> q = new LambdaQueryWrapper<SensitiveWord>();
        if (StringUtils.hasText(keyword)) {
            q.like(SensitiveWord::getWord, keyword);
        }
        q.orderByDesc(SensitiveWord::getCreatedAt);
        IPage<SensitiveWord> p = wordMapper.selectPage(
                new Page<>(pageParam(page), sizeParam(size, 100)), q);
        return PageResult.of(p.getRecords().stream().map(this::wordVO).toList(),
                p.getTotal(), p.getCurrent(), p.getSize());
    }

    public SensitiveWordVO addWord(SensitiveWordRequest req) {
        Long count = wordMapper.selectCount(new LambdaQueryWrapper<SensitiveWord>()
                .eq(SensitiveWord::getWord, req.getWord()));
        if (count != null && count > 0) {
            throw new BusinessException(ResultCode.CONFLICT, "该敏感词已存在");
        }
        SensitiveWord w = new SensitiveWord();
        applyWord(w, req);
        w.setCreatedAt(TimeUtil.now());
        w.setUpdatedAt(TimeUtil.now());
        wordMapper.insert(w);
        sensitiveWordFilter.notifyChanged();
        return wordVO(w);
    }

    public SensitiveWordVO updateWord(Long id, SensitiveWordRequest req) {
        SensitiveWord w = wordMapper.selectById(id);
        if (w == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "敏感词不存在");
        }
        applyWord(w, req);
        w.setUpdatedAt(TimeUtil.now());
        wordMapper.updateById(w);
        sensitiveWordFilter.notifyChanged();
        return wordVO(w);
    }

    public void deleteWord(Long id) {
        wordMapper.deleteById(id);
        sensitiveWordFilter.notifyChanged();
    }

    public PageResult<AuditLogVO> logs(int page, int size, Long roomId, String action) {
        LambdaQueryWrapper<AuditLog> q = new LambdaQueryWrapper<AuditLog>();
        if (roomId != null) {
            q.eq(AuditLog::getRoomId, roomId);
        }
        if (StringUtils.hasText(action)) {
            q.eq(AuditLog::getAction, action);
        }
        q.orderByDesc(AuditLog::getCreatedAt);
        IPage<AuditLog> p = auditLogMapper.selectPage(new Page<>(pageParam(page), sizeParam(size, 100)), q);
        return PageResult.of(p.getRecords().stream().map(this::logVO).toList(),
                p.getTotal(), p.getCurrent(), p.getSize());
    }

    private void applyWord(SensitiveWord w, SensitiveWordRequest req) {
        w.setWord(req.getWord());
        w.setLevel(StringUtils.hasText(req.getLevel()) ? req.getLevel() : "BLOCK");
        w.setReplacement(req.getReplacement());
        w.setEnabled(req.getEnabled() == null ? 1 : req.getEnabled());
    }

    private SensitiveWordVO wordVO(SensitiveWord w) {
        SensitiveWordVO vo = new SensitiveWordVO();
        vo.setId(w.getId());
        vo.setWord(w.getWord());
        vo.setLevel(w.getLevel());
        vo.setReplacement(w.getReplacement());
        vo.setEnabled(w.getEnabled());
        vo.setCreatedAt(TimeUtil.fmt(w.getCreatedAt()));
        return vo;
    }

    private AuditLogVO logVO(AuditLog l) {
        AuditLogVO vo = new AuditLogVO();
        vo.setId(l.getId());
        vo.setRoomId(l.getRoomId());
        vo.setUserId(l.getUserId());
        vo.setDanmakuId(l.getDanmakuId());
        vo.setAction(l.getAction());
        vo.setRuleValue(l.getRuleValue());
        vo.setReason(l.getReason());
        vo.setContent(l.getContent());
        vo.setCreatedAt(TimeUtil.fmt(l.getCreatedAt()));
        return vo;
    }

    private void notifyResult(Danmaku d, String status, String reason) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("userId", d.getUserId());
        data.put("danmakuId", d.getId());
        data.put("status", status);
        data.put("reason", reason == null ? "" : reason);
        broadcaster.publish(WsMessage.of("DANMAKU_RESULT", d.getRoomId(), data));
    }

    private String nicknameOf(Long userId) {
        if (userId == null) {
            return "匿名观众";
        }
        SysUser u = userMapper.selectById(userId);
        return u == null ? "匿名观众" : u.getNickname();
    }

    private int pageParam(int page) {
        return Math.max(1, page);
    }

    private int sizeParam(int size, int max) {
        return Math.max(1, Math.min(size, max));
    }

    private SysUser requireUser(Long id) {
        SysUser u = userMapper.selectById(id);
        if (u == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "用户不存在");
        }
        return u;
    }

    private Danmaku requireDanmaku(Long id) {
        Danmaku d = danmakuMapper.selectById(id);
        if (d == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "弹幕不存在");
        }
        return d;
    }
}
