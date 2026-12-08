package cn.edu.ljcul.live.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI livePlatformOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("基于 Spring Boot 的在线直播互动平台 - API")
                        .version("v1.0")
                        .description("前后端分离架构。重点模块为可配置弹幕治理：推送密度、推送节奏、过载阈值与内容质量阈值。"))
                .addSecurityItem(new SecurityRequirement().addList("Bearer"))
                .components(new Components().addSecuritySchemes("Bearer",
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")));
    }
}
