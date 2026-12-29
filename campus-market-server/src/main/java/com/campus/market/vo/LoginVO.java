package com.campus.market.vo;

import lombok.Data;

/**
 * 登录结果。
 */
@Data
public class LoginVO {

    private String token;
    private String tokenType = "Bearer";
    /** 有效期（秒） */
    private Long expiresIn;
    private UserVO user;
}
