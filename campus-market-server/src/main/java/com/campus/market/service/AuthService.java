package com.campus.market.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.market.common.BizException;
import com.campus.market.common.ResultCode;
import com.campus.market.dto.LoginRequest;
import com.campus.market.dto.RegisterRequest;
import com.campus.market.entity.User;
import com.campus.market.mapper.UserMapper;
import com.campus.market.util.JwtUtil;
import com.campus.market.vo.LoginVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 注册、登录与验证码。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserMapper userMapper;
    private final SmsCodeService smsCodeService;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final UserService userService;

    public String sendCode(String phone) {
        return smsCodeService.send(phone);
    }

    @Transactional
    public Long register(RegisterRequest req) {
        smsCodeService.verify(req.getPhone(), req.getCode());

        Long phoneCount = userMapper.selectCount(
                Wrappers.<User>lambdaQuery().eq(User::getPhone, req.getPhone()));
        if (phoneCount != null && phoneCount > 0) {
            throw new BizException(ResultCode.PHONE_EXISTS);
        }
        Long nickCount = userMapper.selectCount(
                Wrappers.<User>lambdaQuery().eq(User::getNickname, req.getNickname()));
        if (nickCount != null && nickCount > 0) {
            throw new BizException(ResultCode.NICKNAME_EXISTS);
        }

        User user = new User();
        user.setPhone(req.getPhone());
        user.setNickname(req.getNickname());
        user.setPasswordHash(passwordEncoder.encode(req.getPassword()));
        // 新用户默认未认证：只能浏览，不能发布与交易
        user.setVerifyStatus(0);
        user.setCreditScore(60);
        user.setDealCount(0);
        user.setStatus(0);
        user.setPostVisible(0);
        user.setAllowSearch(1);
        user.setAllowStrangerMsg(0);
        user.setPushEnabled(1);
        user.setCampusId(0);
        userMapper.insert(user);
        log.info("新用户注册成功：id={} nickname={}", user.getId(), user.getNickname());
        return user.getId();
    }

    public LoginVO login(LoginRequest req) {
        User user = userMapper.selectOne(Wrappers.<User>lambdaQuery()
                .and(w -> w.eq(User::getPhone, req.getAccount())
                        .or()
                        .eq(User::getNickname, req.getAccount()))
                .last("limit 1"));

        if (user == null || !passwordEncoder.matches(req.getPassword(), user.getPasswordHash())) {
            throw new BizException(ResultCode.LOGIN_FAILED);
        }
        if (user.getStatus() != null && user.getStatus() == 2) {
            throw new BizException(ResultCode.ACCOUNT_DISABLED);
        }

        List<String> roles = userService.roles(user.getId());
        String token = jwtUtil.generate(user.getId(), user.getNickname(), roles);

        User update = new User();
        update.setId(user.getId());
        update.setLastLoginAt(LocalDateTime.now());
        userMapper.updateById(update);

        LoginVO vo = new LoginVO();
        vo.setToken(token);
        vo.setExpiresIn(jwtUtil.getExpireMinutes() * 60);
        vo.setUser(userService.toSelfVO(user));
        return vo;
    }
}
