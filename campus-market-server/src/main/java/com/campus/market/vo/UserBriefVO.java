package com.campus.market.vo;

import com.campus.market.entity.User;
import lombok.Data;

/**
 * 用户简要信息，用于动态、商品、评论等处展示作者，避免暴露完整资料。
 */
@Data
public class UserBriefVO {

    private Long id;
    private String nickname;
    private String avatarUrl;
    /** 0未认证 1待审核 2已认证 */
    private Integer verifyStatus;
    private Integer creditScore;
    /** 是否匿名展示（树洞） */
    private Boolean anonymous;

    /**
     * 由用户实体转换。只暴露昵称、头像、认证与信用分，
     * 不暴露手机号、学号、真实姓名等敏感字段。
     */
    public static UserBriefVO of(User user) {
        UserBriefVO vo = new UserBriefVO();
        if (user == null) {
            vo.setId(0L);
            vo.setNickname("已注销用户");
            vo.setAnonymous(false);
            return vo;
        }
        vo.setId(user.getId());
        vo.setNickname(user.getNickname());
        vo.setAvatarUrl(user.getAvatarUrl());
        vo.setVerifyStatus(user.getVerifyStatus());
        vo.setCreditScore(user.getCreditScore());
        vo.setAnonymous(false);
        return vo;
    }

    public static UserBriefVO anonymousUser() {
        UserBriefVO vo = new UserBriefVO();
        vo.setId(0L);
        vo.setNickname("匿名同学");
        vo.setAnonymous(true);
        vo.setVerifyStatus(2);
        vo.setCreditScore(0);
        return vo;
    }
}
