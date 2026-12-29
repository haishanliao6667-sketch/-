package com.campus.market.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 管理后台入口页跳转。
 *
 * <p>后台是纯静态单页，放在 {@code classpath:/static/admin/index.html}。
 * Spring Boot 的「欢迎页」只对根路径 {@code /} 生效，**子目录 {@code /admin/} 不会自动找 index.html**，
 * 直接访问会走进静态资源解析失败的分支，返回一段错误 JSON。
 * 所以在浏览器里敲 {@code http://localhost:8090/admin/} 看到的是「系统繁忙」而不是后台页面。</p>
 *
 * <p>这里显式转发到真正的文件，访问体验才正常。</p>
 */
@Controller
public class AdminPageController {

    @GetMapping({"/admin", "/admin/"})
    public String index() {
        return "forward:/admin/index.html";
    }
}
