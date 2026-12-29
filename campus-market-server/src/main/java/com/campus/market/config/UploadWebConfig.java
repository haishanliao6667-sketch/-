package com.campus.market.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 上传目录的静态资源映射。
 *
 * <p>{@code t_file} 里存的是 {@code /uploads/2026/10/30/xxx.jpg} 这样的相对路径，
 * 要让浏览器/小程序能直接 GET 到，必须把 {@code /uploads/**} 映射到磁盘目录。
 * {@code SecurityConfig} 里早就放行了 GET {@code /uploads/**}，缺的就是这个映射 ——
 * 不加的话图片能上传成功、却打不开（404）。</p>
 */
@Configuration
public class UploadWebConfig implements WebMvcConfigurer {

    @Value("${campus.upload.local-dir:./uploads}")
    private String localDir;

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        Path dir = Paths.get(localDir).toAbsolutePath().normalize();
        String location = dir.toUri().toString();           // file:/E:/dev/campus-upload/
        if (!location.endsWith("/")) {
            location = location + "/";
        }
        registry.addResourceHandler("/uploads/**").addResourceLocations(location);
    }
}
