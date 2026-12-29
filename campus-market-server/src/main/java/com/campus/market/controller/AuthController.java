package com.campus.market.controller;

import com.campus.market.common.Result;
import com.campus.market.dto.LoginRequest;
import com.campus.market.dto.RegisterRequest;
import com.campus.market.service.AuthService;
import com.campus.market.vo.LoginVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 账号与认证（无需登录即可访问）。
 */
@Tag(name = "01 账号与认证")
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
@Validated
public class AuthController {

    private final AuthService authService;

    @Operation(summary = "发送验证码", description = "开发环境会在响应中回显验证码，同时打印到服务端日志")
    @PostMapping("/code")
    public Result<String> sendCode(
            @RequestParam
            @Pattern(regexp = "^1[3-9]\\d{9}$", message = "手机号格式不正确") String phone) {
        return Result.ok("验证码已发送", authService.sendCode(phone));
    }

    @Operation(summary = "注册", description = "注册后账号处于「未认证」状态，只能浏览")
    @PostMapping("/register")
    public Result<Long> register(@Valid @RequestBody RegisterRequest req) {
        return Result.ok("注册成功", authService.register(req));
    }

    @Operation(summary = "登录", description = "账号可以是手机号或昵称")
    @PostMapping("/login")
    public Result<LoginVO> login(@Valid @RequestBody LoginRequest req) {
        return Result.ok("登录成功", authService.login(req));
    }

    @Operation(summary = "登出", description = "服务端无状态，客户端丢弃 token 即可")
    @PostMapping("/logout")
    public Result<Void> logout() {
        return Result.ok();
    }
}
