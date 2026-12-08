package cn.edu.ljcul.live.controller;

import cn.edu.ljcul.live.common.R;
import cn.edu.ljcul.live.dto.request.LikeRequest;
import cn.edu.ljcul.live.security.SecurityUtils;
import cn.edu.ljcul.live.service.LikeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

@Tag(name = "点赞模块", description = "点赞与点赞数统计")
@RestController
@RequestMapping("/api/rooms")
@RequiredArgsConstructor
public class LikeController {

    private final LikeService likeService;

    @Operation(summary = "点赞")
    @PostMapping("/{id}/like")
    public R<Map<String, Object>> like(@PathVariable Long id,
                                       @RequestBody(required = false) LikeRequest req) {
        int amount = req == null || req.getAmount() == null ? 1 : req.getAmount();
        Long userId = SecurityUtils.requireUserId();
        long total = likeService.like(id, userId, amount);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("roomId", id);
        data.put("likeCount", total);
        data.put("userLikeCount", likeService.userLikes(id, userId));
        return R.ok(data);
    }

    @Operation(summary = "查询点赞数")
    @GetMapping("/{id}/like-count")
    public R<Map<String, Object>> count(@PathVariable Long id) {
        return R.ok(likeService.count(id));
    }
}
