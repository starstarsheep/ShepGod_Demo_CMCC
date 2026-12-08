package cn.edu.ljcul.live.dto.vo;

import lombok.Data;

@Data
public class RoomVO {
    private Long id;
    private String roomNo;
    private String title;
    private String coverUrl;
    private String description;
    private String category;
    private Long streamerId;
    private String streamerName;
    private String status;
    private Long onlineCount;
    private Long likeCount;
    private Long viewCount;
    private String playUrl;
    private String startTime;
    private String endTime;
    /** 仅出现在观看历史列表中 */
    private String lastVisitTime;
    private String playUrlHls;
    /** WebRTC 低延迟播放地址，未启用 WebRTC 时为空 */
    private String playUrlWhep;
}
