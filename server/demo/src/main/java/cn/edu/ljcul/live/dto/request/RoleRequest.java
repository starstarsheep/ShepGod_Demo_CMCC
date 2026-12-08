package cn.edu.ljcul.live.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

@Data
public class RoleRequest {
    @NotBlank(message = "角色不能为空")
    @Pattern(regexp = "^(USER|STREAMER)$", message = "角色只能是 USER 或 STREAMER")
    private String role;
}
