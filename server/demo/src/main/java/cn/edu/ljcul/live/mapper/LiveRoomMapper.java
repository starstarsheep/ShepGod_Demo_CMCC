package cn.edu.ljcul.live.mapper;

import cn.edu.ljcul.live.entity.LiveRoom;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

@Mapper
public interface LiveRoomMapper extends BaseMapper<LiveRoom> {

    @Select("SELECT COUNT(*) FROM live_room WHERE deleted = 0")
    long countAll();

    @Select("SELECT COUNT(*) FROM live_room WHERE deleted = 0 AND status = #{status}")
    long countByStatus(@Param("status") String status);

    /** 原子自增点赞数，避免读-改-写并发丢失更新 */
    @Update("UPDATE live_room SET like_count = COALESCE(like_count, 0) + #{amount} WHERE id = #{roomId}")
    int increaseLikeCount(@Param("roomId") long roomId, @Param("amount") int amount);

    @Select("SELECT like_count FROM live_room WHERE id = #{roomId}")
    Long selectLikeCount(@Param("roomId") long roomId);

    @Select("SELECT COALESCE(SUM(like_count), 0) FROM live_room")
    long totalLikes();

    @Update("UPDATE live_room SET view_count = COALESCE(view_count, 0) + 1 WHERE id = #{roomId}")
    int increaseViewCount(@Param("roomId") long roomId);

    @Select("SELECT r.id AS roomId, r.title AS title, "
            + "COUNT(d.id) AS danmakuCount, r.like_count AS likeCount "
            + "FROM live_room r LEFT JOIN danmaku d ON d.room_id = r.id "
            + "WHERE r.deleted = 0 GROUP BY r.id, r.title, r.like_count "
            + "ORDER BY danmakuCount DESC LIMIT #{limit}")
    List<Map<String, Object>> topRooms(@Param("limit") int limit);

    @Select("SELECT category, COUNT(*) AS roomCount, "
            + "CAST(SUM(CASE WHEN status = 'LIVE' THEN 1 ELSE 0 END) AS SIGNED) AS liveCount "
            + "FROM live_room WHERE deleted = 0 AND category IS NOT NULL AND category <> '' "
            + "GROUP BY category ORDER BY roomCount DESC, category ASC")
    List<Map<String, Object>> categoryStats();
}
