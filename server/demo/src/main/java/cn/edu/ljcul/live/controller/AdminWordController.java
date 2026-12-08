package cn.edu.ljcul.live.controller;

import cn.edu.ljcul.live.common.PageResult;
import cn.edu.ljcul.live.common.R;
import cn.edu.ljcul.live.dto.request.SensitiveWordRequest;
import cn.edu.ljcul.live.dto.vo.SensitiveWordVO;
import cn.edu.ljcul.live.service.AdminService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@Tag(name = "后台-敏感词管理")
@RestController
@RequestMapping("/api/admin/sensitive-words")
@RequiredArgsConstructor
public class AdminWordController {

    private final AdminService adminService;

    @Operation(summary = "敏感词列表")
    @GetMapping
    public R<PageResult<SensitiveWordVO>> words(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String keyword) {
        return R.ok(adminService.words(page, size, keyword));
    }

    @Operation(summary = "新增敏感词")
    @PostMapping
    public R<SensitiveWordVO> add(@Valid @RequestBody SensitiveWordRequest req) {
        return R.ok(adminService.addWord(req));
    }

    @Operation(summary = "修改敏感词")
    @PutMapping("/{id}")
    public R<SensitiveWordVO> update(@PathVariable Long id,
                                     @Valid @RequestBody SensitiveWordRequest req) {
        return R.ok(adminService.updateWord(id, req));
    }

    @Operation(summary = "删除敏感词")
    @DeleteMapping("/{id}")
    public R<Object> delete(@PathVariable Long id) {
        adminService.deleteWord(id);
        return R.ok();
    }
}
