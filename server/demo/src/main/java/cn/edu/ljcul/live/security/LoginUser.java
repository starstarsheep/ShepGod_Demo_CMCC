package cn.edu.ljcul.live.security;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.io.Serializable;

@Data
@AllArgsConstructor
public class LoginUser implements Serializable {
    private Long userId;
    private String username;
    private String role;
}
