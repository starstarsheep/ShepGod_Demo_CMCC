package cn.edu.ljcul.live.mapper;

import cn.edu.ljcul.live.entity.DanmakuDailyStat;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@Mapper
public interface DanmakuDailyStatMapper extends BaseMapper<DanmakuDailyStat> {

    @Insert("INSERT INTO danmaku_daily_stat (room_id, stat_date, approved_count, created_at, updated_at) "
            + "VALUES (#{roomId}, #{date}, #{delta}, NOW(), NOW()) "
            + "ON DUPLICATE KEY UPDATE approved_count = approved_count + #{delta}, updated_at = NOW()")
    int addApproved(@Param("roomId") Long roomId, @Param("date") LocalDate date, @Param("delta") long delta);

    @Select("SELECT COALESCE(SUM(approved_count), 0) FROM danmaku_daily_stat")
    long totalApproved();

    @Select("SELECT stat_date AS day, SUM(approved_count) AS cnt FROM danmaku_daily_stat "
            + "WHERE stat_date >= #{from} GROUP BY stat_date ORDER BY stat_date")
    List<Map<String, Object>> dailyApproved(@Param("from") LocalDate from);

    @Select("SELECT r.id AS roomId, r.title AS title, COALESCE(SUM(s.approved_count), 0) AS danmakuCount, "
            + "r.like_count AS likeCount FROM live_room r "
            + "LEFT JOIN danmaku_daily_stat s ON s.room_id = r.id "
            + "WHERE r.deleted = 0 GROUP BY r.id, r.title, r.like_count "
            + "ORDER BY danmakuCount DESC LIMIT #{limit}")
    List<Map<String, Object>> topRooms(@Param("limit") int limit);
}
