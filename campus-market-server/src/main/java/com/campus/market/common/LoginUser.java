package com.campus.market.common;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.Collections;
import java.util.List;

/**
 * 当前登录用户（由 JWT 解析得到，随请求线程传递）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LoginUser implements Serializable {

    private Long userId;
    private String nickname;
    /** 角色编码：SUPER_ADMIN / MODERATOR / SUPPORT，普通用户为空 */
    private List<String> roles;

    public boolean isAdmin() {
        return roles != null && !roles.isEmpty();
    }

    public List<String> safeRoles() {
        return roles == null ? Collections.emptyList() : roles;
    }
}
