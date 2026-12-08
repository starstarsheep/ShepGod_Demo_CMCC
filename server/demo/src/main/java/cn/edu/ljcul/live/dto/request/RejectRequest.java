package cn.edu.ljcul.live.dto.request;

import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class RejectRequest {
    @Size(max = 128, message = "拒绝原因最长 128 字符")
    private String reason = "内容不符合平台规范";
}
