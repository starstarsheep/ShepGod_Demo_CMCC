package cn.edu.ljcul.live.dto.vo;

import lombok.Data;

@Data
public class SensitiveWordVO {
    private Long id;
    private String word;
    private String level;
    private String replacement;
    private Integer enabled;
    private String createdAt;
}
