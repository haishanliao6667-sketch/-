package com.campus.market.controller;

import com.campus.market.common.Result;
import com.campus.market.service.UploadService;
import com.campus.market.vo.UploadVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 图片上传。
 *
 * <p>只做「传一张图、返回可访问地址」这一件事；图片与业务对象的绑定（商品图、动态图）
 * 由各自的接口用返回的 URL 自己去存 {@code images} 数组。</p>
 */
@Tag(name = "14 上传", description = "图片上传与访问")
@RestController
@RequestMapping("/api/v1/uploads")
@RequiredArgsConstructor
public class UploadController {

    private final UploadService uploadService;

    @Operation(summary = "上传图片",
            description = "multipart/form-data，字段名 file。只收 jpeg/png/webp，单张默认不超过 300KB，"
                    + "每人每天默认 50 张。返回的 url 可直接放进商品的 images 或动态的 images")
    @PostMapping
    public Result<UploadVO> upload(@RequestParam("file") MultipartFile file) {
        return Result.ok("上传成功", uploadService.store(file));
    }

    @Operation(summary = "今日已上传张数", description = "客户端可据此提示剩余配额")
    @GetMapping("/quota")
    public Result<Long> quota() {
        Long userId = com.campus.market.common.UserContext.requireUserId();
        return Result.ok(uploadService.todayCount(userId));
    }
}
