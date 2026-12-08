package cn.edu.ljcul.live.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("live_room")
public class LiveRoom {
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    private String roomNo;
    private String title;
    private String coverUrl;
    private String description;
    private String category;
    private Long streamerId;
    private String streamKey;
    private String playUrl;
    private String status;
    private Integer onlineCount;
    private Long likeCount;
    private Long viewCount;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private Integer deleted;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
