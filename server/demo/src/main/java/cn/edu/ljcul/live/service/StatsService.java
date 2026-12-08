package cn.edu.ljcul.live.service;

import cn.edu.ljcul.live.dto.vo.StatsVO;
import cn.edu.ljcul.live.mapper.*;
import cn.edu.ljcul.live.websocket.OnlineCounter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class StatsService {

    private final SysUserMapper userMapper;
    private final LiveRoomMapper roomMapper;
    private final DanmakuMapper danmakuMapper;
    private final DanmakuDailyStatMapper dailyStatMapper;
    private final AuditLogMapper auditLogMapper;
    private final OnlineCounter onlineCounter;

    public StatsVO overview() {
        StatsVO vo = new StatsVO();
        vo.setUserCount(userMapper.countAll());
        vo.setRoomCount(roomMapper.countAll());
        vo.setLiveRoomCount(roomMapper.countByStatus("LIVE"));
        vo.setDanmakuCount(dailyStatMapper.totalApproved());
        vo.setLikeCount(roomMapper.totalLikes());
        vo.setOnlineTotal(onlineCounter.totalOnline());
        vo.setPendingCount(danmakuMapper.countByStatus("PENDING"));
        vo.setDanmakuTrend(trend(7));
        vo.setGovernance(governanceRaw(7));
        vo.setTopRooms(dailyStatMapper.topRooms(5));
        return vo;
    }

    public List<Map<String, Object>> trend(int days) {
        int range = clampDays(days);
        LocalDate today = LocalDate.now();
        LocalDate start = today.minusDays(range - 1L);
        LocalDateTime from = start.atStartOfDay();
        List<Map<String, Object>> rows = dailyStatMapper.dailyApproved(start);
        Map<String, Long> countByDay = new HashMap<>();
        for (Map<String, Object> row : rows) {
            String day = dayKey(row.get("day"));
            Object cnt = row.get("cnt");
            if (day != null && cnt instanceof Number n) {
                countByDay.put(day, n.longValue());
            }
        }
        Map<String, Long> blockedByDay = new HashMap<>();
        for (Map<String, Object> row : auditLogMapper.dailyBlockedTrend(from)) {
            String day = dayKey(row.get("day"));
            Object cnt = row.get("cnt");
            if (day != null && cnt instanceof Number n) {
                blockedByDay.put(day, n.longValue());
            }
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (LocalDate d = start; !d.isAfter(today); d = d.plusDays(1)) {
            String day = d.toString();
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("date", day);
            item.put("count", countByDay.getOrDefault(day, 0L));
            item.put("blockedCount", blockedByDay.getOrDefault(day, 0L));
            result.add(item);
        }
        return result;
    }

    private String dayKey(Object day) {
        if (day == null) {
            return null;
        }
        String s = String.valueOf(day);
        return s.length() >= 10 ? s.substring(0, 10) : s;
    }

    public Map<String, Object> governance(int days) {
        return governanceRaw(clampDays(days));
    }

    public List<Map<String, Object>> topRooms(int limit) {
        return dailyStatMapper.topRooms(Math.max(1, Math.min(limit, 20)));
    }

    private Map<String, Object> governanceRaw(int days) {
        LocalDateTime from = LocalDateTime.now().minusDays(clampDays(days));
        long passed = auditLogMapper.countPassed(from);
        long folded = auditLogMapper.countByAction(from, "FOLD");
        long review = auditLogMapper.countByAction(from, "PENDING");
        long blocked = auditLogMapper.countBlocked(from);
        long total = passed + folded + review + blocked;
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", total);
        result.put("passed", passed);
        result.put("folded", folded);
        result.put("review", review);
        result.put("blocked", blocked);
        result.put("passRate", rate(passed, total));
        result.put("foldRate", rate(folded, total));
        result.put("reviewRate", rate(review, total));
        result.put("blockRate", rate(blocked, total));
        List<Map<String, Object>> actionGroups = auditLogMapper.groupAction(from);
        result.put("byAction", actionGroups);
        long overload = 0L;
        for (Map<String, Object> row : actionGroups) {
            if (row != null && "OVERLOAD_DROP".equals(String.valueOf(row.get("action")))) {
                Object cnt = row.get("cnt");
                if (cnt instanceof Number n) {
                    overload = n.longValue();
                }
            }
        }
        result.put("overloadCount", overload);
        return result;
    }

    private double rate(long part, long total) {
        return total == 0 ? 0.0 : Math.round(part * 10000.0 / total) / 100.0;
    }

    private int clampDays(int days) {
        return Math.max(1, Math.min(days, 90));
    }
}
