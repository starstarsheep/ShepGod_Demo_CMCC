package cn.edu.ljcul.live.dto.vo;

import lombok.Data;

import java.util.List;
import java.util.Map;

@Data
public class StatsVO {
    private long userCount;
    private long roomCount;
    private long liveRoomCount;
    private long danmakuCount;
    private long likeCount;
    private long onlineTotal;
    private long pendingCount;

    private List<Map<String, Object>> danmakuTrend;
    private Map<String, Object> governance;
    private List<Map<String, Object>> topRooms;
}
