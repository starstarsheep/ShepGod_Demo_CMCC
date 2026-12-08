package cn.edu.ljcul.live.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class SensitiveWordRequest {
    @NotBlank(message = "敏感词不能为空")
    @Size(max = 64, message = "敏感词最长 64 字符")
    private String word;

    @Pattern(regexp = "^(BLOCK|REVIEW|REPLACE)$", message = "级别只能是 BLOCK/REVIEW/REPLACE")
    private String level = "BLOCK";

    @Size(max = 64, message = "替换文本最长 64 字符")
    private String replacement;

    @Min(value = 0, message = "启用状态只能为 0 或 1")
    @Max(value = 1, message = "启用状态只能为 0 或 1")
    private Integer enabled = 1;
}
