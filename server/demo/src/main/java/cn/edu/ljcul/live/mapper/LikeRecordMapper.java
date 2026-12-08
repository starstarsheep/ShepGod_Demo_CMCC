package cn.edu.ljcul.live.mapper;

import cn.edu.ljcul.live.entity.LikeRecord;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface LikeRecordMapper extends BaseMapper<LikeRecord> {

    @Select("SELECT COALESCE(SUM(amount), 0) FROM like_record")
    long totalLikes();

    @Select("SELECT COALESCE(SUM(amount), 0) FROM like_record WHERE user_id = #{userId} AND room_id = #{roomId}")
    long userLikes(@Param("userId") long userId, @Param("roomId") long roomId);
}
