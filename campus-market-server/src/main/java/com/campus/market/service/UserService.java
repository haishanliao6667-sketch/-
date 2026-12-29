package com.campus.market.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.market.common.BizException;
import com.campus.market.common.ResultCode;
import com.campus.market.common.UserContext;
import com.campus.market.dto.ChangePasswordRequest;
import com.campus.market.dto.UpdateProfileRequest;
import com.campus.market.dto.VerifyRequest;
import com.campus.market.entity.AdminRole;
import com.campus.market.entity.Block;
import com.campus.market.entity.Campus;
import com.campus.market.entity.Friendship;
import com.campus.market.entity.Item;
import com.campus.market.entity.Post;
import com.campus.market.entity.User;
import com.campus.market.entity.UserInterest;
import com.campus.market.mapper.AdminRoleMapper;
import com.campus.market.mapper.BlockMapper;
import com.campus.market.mapper.CampusMapper;
import com.campus.market.mapper.FriendshipMapper;
import com.campus.market.mapper.ItemMapper;
import com.campus.market.mapper.PostMapper;
import com.campus.market.mapper.UserInterestMapper;
import com.campus.market.mapper.UserMapper;
import com.campus.market.util.MaskUtil;
import com.campus.market.vo.UserVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 用户资料、认证与隐私设置。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserService {

    private final UserMapper userMapper;
    private final CampusMapper campusMapper;
    private final PostMapper postMapper;
    private final ItemMapper itemMapper;
    private final FriendshipMapper friendshipMapper;
    private final UserInterestMapper userInterestMapper;
    private final AdminRoleMapper adminRoleMapper;
    private final BlockMapper blockMapper;
    private final PasswordEncoder passwordEncoder;

    /* ------------------------------------------------------------------ */
    /* 查询                                                               */
    /* ------------------------------------------------------------------ */

    public User requireUser(Long userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(ResultCode.NOT_FOUND, "用户不存在");
        }
        return user;
    }

    /** 要求当前账号已完成学号认证，否则不允许发布与交易 */
    public User requireVerifiedUser(Long userId) {
        User user = requireUser(userId);
        if (user.getStatus() != null && user.getStatus() == 2) {
            throw new BizException(ResultCode.ACCOUNT_DISABLED);
        }
        if (user.getVerifyStatus() == null || user.getVerifyStatus() != 2) {
            if (user.getVerifyStatus() != null && user.getVerifyStatus() == 1) {
                throw new BizException(ResultCode.VERIFY_PENDING);
            }
            throw new BizException(ResultCode.NOT_VERIFIED);
        }
        return user;
    }

    /** 查看自己的资料（含脱敏后的账号信息与隐私设置） */
    public UserVO me() {
        return toSelfVO(requireUser(UserContext.requireUserId()));
    }

    /** 查看他人主页 */
    public UserVO publicProfile(Long targetId) {
        User target = requireUser(targetId);
        Long me = UserContext.userIdOrNull();
        // 拉黑是单向的：被对方拉黑时不可见；自己拉黑对方时仍能进入主页，
        // 否则前端拿不到 blocked 标记，也就无法在主页上「解除拉黑」。
        if (me != null && !me.equals(targetId) && hasBlocked(targetId, me)) {
            throw new BizException(ResultCode.USER_BLOCKED);
        }
        UserVO vo = toPublicVO(target);
        if (me != null) {
            vo.setIsFriend(isFriend(me, targetId));
            if (!me.equals(targetId)) {
                vo.setBlocked(hasBlocked(me, targetId));
            }
        }
        return vo;
    }

    /** blocker 是否已拉黑 blocked（只看一个方向） */
    private boolean hasBlocked(Long blocker, Long blocked) {
        Long count = blockMapper.selectCount(Wrappers.<Block>lambdaQuery()
                .eq(Block::getUserId, blocker)
                .eq(Block::getBlockUserId, blocked));
        return count != null && count > 0;
    }

    /* ------------------------------------------------------------------ */
    /* 修改                                                               */
    /* ------------------------------------------------------------------ */

    @Transactional
    public UserVO updateProfile(UpdateProfileRequest req) {
        Long userId = UserContext.requireUserId();
        User user = requireUser(userId);

        if (StringUtils.hasText(req.getNickname()) && !req.getNickname().equals(user.getNickname())) {
            Long count = userMapper.selectCount(
                    Wrappers.<User>lambdaQuery().eq(User::getNickname, req.getNickname()));
            if (count != null && count > 0) {
                throw new BizException(ResultCode.NICKNAME_EXISTS);
            }
            user.setNickname(req.getNickname());
        }
        if (req.getAvatarUrl() != null) {
            user.setAvatarUrl(req.getAvatarUrl());
        }
        if (req.getSignature() != null) {
            user.setSignature(req.getSignature());
        }
        if (req.getGender() != null) {
            user.setGender(req.getGender());
        }
        if (req.getCollege() != null) {
            user.setCollege(req.getCollege());
        }
        if (req.getMajor() != null) {
            user.setMajor(req.getMajor());
        }
        if (req.getGrade() != null) {
            user.setGrade(req.getGrade());
        }
        if (req.getCampusId() != null) {
            user.setCampusId(req.getCampusId());
        }
        if (req.getBuilding() != null) {
            user.setBuilding(req.getBuilding());
        }
        if (req.getPostVisible() != null) {
            user.setPostVisible(req.getPostVisible());
        }
        if (req.getAllowSearch() != null) {
            user.setAllowSearch(req.getAllowSearch());
        }
        if (req.getAllowStrangerMsg() != null) {
            user.setAllowStrangerMsg(req.getAllowStrangerMsg());
        }
        if (req.getPushEnabled() != null) {
            user.setPushEnabled(req.getPushEnabled());
        }
        userMapper.updateById(user);

        if (req.getInterests() != null) {
            saveInterests(userId, req.getInterests());
        }
        return toSelfVO(user);
    }

    @Transactional
    public void changePassword(ChangePasswordRequest req) {
        Long userId = UserContext.requireUserId();
        User user = requireUser(userId);
        if (!passwordEncoder.matches(req.getOldPassword(), user.getPasswordHash())) {
            throw new BizException(ResultCode.OLD_PASSWORD_WRONG);
        }
        user.setPasswordHash(passwordEncoder.encode(req.getNewPassword()));
        userMapper.updateById(user);
        log.info("用户 {} 修改了密码", userId);
    }

    /** 提交学号认证，进入管理员审核队列 */
    @Transactional
    public void submitVerify(VerifyRequest req) {
        Long userId = UserContext.requireUserId();
        User user = requireUser(userId);
        if (user.getVerifyStatus() != null && user.getVerifyStatus() == 2) {
            throw new BizException(ResultCode.PARAM_ERROR, "你已完成认证，无需重复提交");
        }
        Long count = userMapper.selectCount(Wrappers.<User>lambdaQuery()
                .eq(User::getStudentNo, req.getStudentNo())
                .ne(User::getId, userId));
        if (count != null && count > 0) {
            throw new BizException(ResultCode.STUDENT_NO_EXISTS);
        }
        user.setStudentNo(req.getStudentNo());
        user.setRealName(req.getRealName());
        user.setCollege(req.getCollege());
        user.setMajor(req.getMajor());
        user.setGrade(req.getGrade());
        user.setVerifyStatus(1);
        // 置空串而非 null：MyBatis-Plus 默认跳过 null 字段，
        // 用 null 清不掉上一次的驳回原因
        user.setVerifyRemark("");
        userMapper.updateById(user);
        log.info("用户 {} 提交学号认证：{} / {}", userId, req.getStudentNo(), req.getRealName());
    }

    private void saveInterests(Long userId, List<String> tags) {
        userInterestMapper.delete(Wrappers.<UserInterest>lambdaQuery().eq(UserInterest::getUserId, userId));
        for (String tag : tags) {
            if (!StringUtils.hasText(tag)) {
                continue;
            }
            UserInterest interest = new UserInterest();
            interest.setUserId(userId);
            interest.setTag(tag.trim());
            interest.setWeight(1);
            userInterestMapper.insert(interest);
        }
    }

    /* ------------------------------------------------------------------ */
    /* VO 转换                                                            */
    /* ------------------------------------------------------------------ */

    public UserVO toPublicVO(User user) {
        UserVO vo = baseVO(user);
        vo.setPostCount(countPosts(user.getId()));
        vo.setItemCount(countItems(user.getId()));
        vo.setFriendCount(countFriends(user.getId()));
        return vo;
    }

    public UserVO toSelfVO(User user) {
        UserVO vo = toPublicVO(user);
        // 敏感字段一律脱敏后返回
        vo.setPhoneMasked(MaskUtil.phone(user.getPhone()));
        vo.setStudentNoMasked(MaskUtil.studentNo(user.getStudentNo()));
        vo.setEmailMasked(MaskUtil.email(user.getEmail()));
        vo.setPostVisible(user.getPostVisible());
        vo.setAllowSearch(user.getAllowSearch());
        vo.setAllowStrangerMsg(user.getAllowStrangerMsg());
        vo.setPushEnabled(user.getPushEnabled());
        // 驳回原因只给本人看，不进公开资料；空串归一成 null，前端不必处理空值
        vo.setVerifyRemark(StringUtils.hasText(user.getVerifyRemark()) ? user.getVerifyRemark() : null);
        return vo;
    }

    private UserVO baseVO(User user) {
        UserVO vo = new UserVO();
        vo.setId(user.getId());
        vo.setNickname(user.getNickname());
        vo.setAvatarUrl(user.getAvatarUrl());
        vo.setSignature(user.getSignature());
        vo.setGender(user.getGender());
        vo.setCollege(user.getCollege());
        vo.setMajor(user.getMajor());
        vo.setGrade(user.getGrade());
        vo.setCampusId(user.getCampusId());
        vo.setBuilding(user.getBuilding());
        vo.setVerifyStatus(user.getVerifyStatus());
        vo.setCreditScore(user.getCreditScore());
        vo.setDealCount(user.getDealCount());
        vo.setGoodRate(user.getGoodRate());
        vo.setFulfillRate(user.getFulfillRate());
        vo.setCreatedAt(user.getCreatedAt());
        if (user.getCampusId() != null && user.getCampusId() > 0) {
            Campus campus = campusMapper.selectById(user.getCampusId());
            if (campus != null) {
                vo.setCampusName(campus.getName());
            }
        }
        return vo;
    }

    public boolean isFriend(Long userId, Long otherId) {
        if (userId == null || otherId == null || userId.equals(otherId)) {
            return false;
        }
        Long count = friendshipMapper.selectCount(Wrappers.<Friendship>lambdaQuery()
                .eq(Friendship::getUserId, userId)
                .eq(Friendship::getFriendId, otherId));
        return count != null && count > 0;
    }

    public List<String> roles(Long userId) {
        return adminRoleMapper.selectList(Wrappers.<AdminRole>lambdaQuery()
                        .eq(AdminRole::getUserId, userId))
                .stream().map(AdminRole::getRole).toList();
    }

    private int countPosts(Long userId) {
        Long c = postMapper.selectCount(Wrappers.<Post>lambdaQuery()
                .eq(Post::getUserId, userId).eq(Post::getStatus, 1));
        return c == null ? 0 : c.intValue();
    }

    private int countItems(Long userId) {
        Long c = itemMapper.selectCount(Wrappers.<Item>lambdaQuery()
                .eq(Item::getUserId, userId).eq(Item::getStatus, 1));
        return c == null ? 0 : c.intValue();
    }

    private int countFriends(Long userId) {
        Long c = friendshipMapper.selectCount(Wrappers.<Friendship>lambdaQuery()
                .eq(Friendship::getUserId, userId));
        return c == null ? 0 : c.intValue();
    }
}
