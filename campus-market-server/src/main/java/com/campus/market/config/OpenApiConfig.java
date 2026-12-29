package com.campus.market.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 接口文档配置，访问地址：http://localhost:8080/doc.html
 */
@Configuration
public class OpenApiConfig {

    private static final String SCHEME = "bearerAuth";

    @Bean
    public OpenAPI campusMarketOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("校园集市 API")
                        .version("1.0.0")
                        .description("""
                                基于 Android 的校园闲置交易与社区互动平台 —— 服务端接口文档。

                                **鉴权方式**：先调用 `/api/v1/auth/login` 获取 token，
                                再点击右上角 Authorize 填入 token（无需 Bearer 前缀）。

                                **模块划分**：账号认证 / 社区内容 / 互动 / 闲置交易 / 好友与私信 / 搜索推荐 / 内容治理。
                                """)
                        .contact(new Contact().name("段浩").email("162440123@nuaa.edu.cn")))
                .components(new Components().addSecuritySchemes(SCHEME,
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("请求头形如：Authorization: Bearer {token}")))
                .addSecurityItem(new SecurityRequirement().addList(SCHEME));
    }
}
