package cn.edu.ljcul.live.mapper;

import cn.edu.ljcul.live.entity.AuditLog;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Mapper
public interface AuditLogMapper extends BaseMapper<AuditLog> {

    @Select("SELECT action AS action, COUNT(*) AS cnt FROM audit_log "
            + "WHERE created_at >= #{from} GROUP BY action ORDER BY cnt DESC")
    List<Map<String, Object>> groupAction(@Param("from") LocalDateTime from);

    @Select("SELECT COUNT(*) FROM audit_log WHERE created_at >= #{from} "
            + "AND action NOT IN ('PASS', 'PENDING', 'MANUAL_APPROVE', 'FOLD', 'CONFIG_UPDATE')")
    long countBlocked(@Param("from") LocalDateTime from);

    @Select("SELECT DATE(created_at) AS day, COUNT(*) AS cnt FROM audit_log "
            + "WHERE created_at >= #{from} "
            + "AND action NOT IN ('PASS', 'PENDING', 'MANUAL_APPROVE', 'FOLD', 'CONFIG_UPDATE') "
            + "GROUP BY DATE(created_at) ORDER BY DATE(created_at)")
    List<Map<String, Object>> dailyBlockedTrend(@Param("from") LocalDateTime from);

    @Select("SELECT COUNT(*) FROM audit_log WHERE created_at >= #{from} AND action = 'PASS'")
    long countPassed(@Param("from") LocalDateTime from);

    @Select("SELECT COUNT(*) FROM audit_log WHERE created_at >= #{from} AND action = #{action}")
    long countByAction(@Param("from") LocalDateTime from, @Param("action") String action);
}
