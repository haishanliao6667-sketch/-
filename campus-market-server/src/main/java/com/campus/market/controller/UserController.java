package com.campus.market.controller;

import com.campus.market.common.Result;
import com.campus.market.common.UserContext;
import com.campus.market.dto.ChangePasswordRequest;
import com.campus.market.dto.UpdateProfileRequest;
import com.campus.market.dto.VerifyRequest;
import com.campus.market.service.UserService;
import com.campus.market.vo.UserVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 个人资料、学号认证与隐私设置。
 */
@Tag(name = "02 用户中心")
@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @Operation(summary = "我的资料", description = "含脱敏后的手机号、学号，以及隐私设置")
    @GetMapping("/me")
    public Result<UserVO> me() {
        return Result.ok(userService.me());
    }

    @Operation(summary = "修改资料与隐私设置")
    @PutMapping("/me")
    public Result<UserVO> updateProfile(@Valid @RequestBody UpdateProfileRequest req) {
        return Result.ok("保存成功", userService.updateProfile(req));
    }

    @Operation(summary = "修改密码")
    @PutMapping("/me/password")
    public Result<Void> changePassword(@Valid @RequestBody ChangePasswordRequest req) {
        userService.changePassword(req);
        return Result.ok("密码已修改，请重新登录", null);
    }

    @Operation(summary = "提交学号认证", description = "提交后进入管理员审核队列，审核通过才能发布与交易")
    @PostMapping("/verify")
    public Result<Void> verify(@Valid @RequestBody VerifyRequest req) {
        userService.submitVerify(req);
        return Result.ok("认证申请已提交，请等待审核", null);
    }

    @Operation(summary = "他人主页", description = "游客可访问")
    @GetMapping("/{id}/profile")
    public Result<UserVO> profile(@PathVariable Long id) {
        return Result.ok(userService.publicProfile(id));
    }
}
