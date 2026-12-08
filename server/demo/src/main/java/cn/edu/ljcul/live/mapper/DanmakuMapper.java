package cn.edu.ljcul.live.mapper;

import cn.edu.ljcul.live.entity.Danmaku;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Mapper
public interface DanmakuMapper extends BaseMapper<Danmaku> {

    @Select("SELECT COUNT(*) FROM danmaku")
    long countAll();

    @Select("SELECT COUNT(*) FROM danmaku WHERE status = #{status}")
    long countByStatus(@Param("status") String status);

    @Select("SELECT DATE(sent_at) AS day, COUNT(*) AS cnt FROM danmaku "
            + "WHERE sent_at >= #{from} GROUP BY DATE(sent_at) ORDER BY day")
    List<Map<String, Object>> dailyTrend(@Param("from") LocalDateTime from);

    @Select("SELECT COUNT(*) FROM danmaku WHERE room_id = #{roomId}")
    long countByRoom(@Param("roomId") long roomId);
}
