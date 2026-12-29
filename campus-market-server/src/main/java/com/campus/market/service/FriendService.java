package com.campus.market.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.campus.market.common.BizException;
import com.campus.market.common.PageResult;
import com.campus.market.common.ResultCode;
import com.campus.market.common.UserContext;
import com.campus.market.dto.FriendRequestCreate;
import com.campus.market.dto.FriendUpdateRequest;
import com.campus.market.entity.Block;
import com.campus.market.entity.FriendRequest;
import com.campus.market.entity.Friendship;
import com.campus.market.entity.User;
import com.campus.market.mapper.BlockMapper;
import com.campus.market.mapper.FriendRequestMapper;
import com.campus.market.mapper.FriendshipMapper;
import com.campus.market.mapper.UserMapper;
import com.campus.market.vo.FriendRequestVO;
import com.campus.market.vo.FriendVO;
import com.campus.market.vo.RelationVO;
import com.campus.market.vo.UserBriefVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 好友关系：申请、处理、分组备注、删除、黑名单。
 *
 * <h3>存储口径</h3>
 * <p>{@code t_friendship} 采用<b>双行对称存储</b>：A 与 B 成为好友时写
 * (A→B) 和 (B→A) 两行，各自带自己的备注与分组。好处是「我的好友列表」
 * 只需 {@code where user_id = 我} 一条索引查询，不必 OR 两个方向；
 * 代价是删除时必须两行一起删，本类统一用 {@link #unlink} 处理。</p>
 *
 * <h3>拉黑语义</h3>
 * <p>拉黑是<b>单向</b>的：我拉黑你，你就不能再申请加我、不能给我私信、
 * 看不到我的主页；拉黑时连带解除好友关系（{@code t_friendship} 双向删除）。
 * 判断时两个方向都要查，因此有 {@link #isBlockedEither}。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FriendService {

    /** 申请状态 */
    public static final int REQ_PENDING = 0;
    public static final int REQ_ACCEPTED = 1;
    public static final int REQ_REJECTED = 2;
    public static final int REQ_EXPIRED = 3;

    /** 默认分组 */
    public static final String DEFAULT_GROUP = "同学";

    private static final int MAX_PAGE_SIZE = 50;
    private static final int MUTUAL_LIMIT = 20;

    private final FriendshipMapper friendshipMapper;
    private final FriendRequestMapper friendRequestMapper;
    private final BlockMapper blockMapper;
    private final UserMapper userMapper;
    private final UserService userService;
    private final NotificationService notificationService;

    /* ================================================================== */
    /* 好友申请                                                           */
    /* ================================================================== */

    @Transactional
    public FriendRequestVO sendRequest(FriendRequestCreate req) {
        Long me = UserContext.requireUserId();
        userService.requireVerifiedUser(me);

        Long target = req.getToUserId();
        if (target == null) {
            throw new BizException(ResultCode.PARAM_ERROR, "请选择要添加的同学");
        }
        if (target.equals(me)) {
            throw new BizException(ResultCode.CANNOT_ADD_SELF);
        }
        User to = userMapper.selectById(target);
        if (to == null) {
            throw new BizException(ResultCode.NOT_FOUND, "该用户不存在");
        }
        if (isBlockedEither(me, target)) {
            throw new BizException(ResultCode.BLOCKED_EACH_OTHER);
        }
        if (isFriend(me, target)) {
            throw new BizException(ResultCode.ALREADY_FRIEND);
        }

        // 对方已经申请过我：直接视为同意，省一次来回
        FriendRequest reverse = friendRequestMapper.selectOne(Wrappers.<FriendRequest>lambdaQuery()
                .eq(FriendRequest::getFromUserId, target)
                .eq(FriendRequest::getToUserId, me)
                .eq(FriendRequest::getStatus, REQ_PENDING)
                .orderByDesc(FriendRequest::getId)
                .last("limit 1"));
        if (reverse != null) {
            acceptRequest(reverse.getId());
            log.info("用户 {} 与 {} 互相申请，已直接成为好友", me, target);
            return toRequestVO(friendRequestMapper.selectById(reverse.getId()), me);
        }

        Long pending = friendRequestMapper.selectCount(Wrappers.<FriendRequest>lambdaQuery()
                .eq(FriendRequest::getFromUserId, me)
                .eq(FriendRequest::getToUserId, target)
                .eq(FriendRequest::getStatus, REQ_PENDING));
        if (pending != null && pending > 0) {
            throw new BizException(ResultCode.FRIEND_REQUEST_EXISTS);
        }

        FriendRequest request = new FriendRequest();
        request.setFromUserId(me);
        request.setToUserId(target);
        request.setMessage(StringUtils.hasText(req.getMessage()) ? req.getMessage().trim() : null);
        request.setStatus(REQ_PENDING);
        friendRequestMapper.insert(request);

        User meUser = userMapper.selectById(me);
        notificationService.push(target, NotificationService.TYPE_FRIEND_REQUEST,
                "有同学想加你为好友",
                (meUser == null ? "一位同学" : meUser.getNickname())
                        + (StringUtils.hasText(request.getMessage()) ? "：" + request.getMessage() : " 请求加你为好友"),
                NotificationService.TARGET_USER, me, me);

        log.info("用户 {} 向 {} 发起好友申请 {}", me, target, request.getId());
        return toRequestVO(request, me);
    }

    /** 我收到的申请 / 我发出的申请 */
    public PageResult<FriendRequestVO> requests(String box, Integer status, long page, long size) {
        Long me = UserContext.requireUserId();
        long safePage = Math.max(page, 1);
        long safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);

        boolean inbound = !"out".equalsIgnoreCase(box);
        LambdaQueryWrapper<FriendRequest> wrapper = Wrappers.<FriendRequest>lambdaQuery();
        if (inbound) {
            wrapper.eq(FriendRequest::getToUserId, me);
        } else {
            wrapper.eq(FriendRequest::getFromUserId, me);
        }
        if (status != null) {
            wrapper.eq(FriendRequest::getStatus, status);
        } else {
            // 默认只看待处理的，历史记录按状态显式查
            wrapper.eq(FriendRequest::getStatus, REQ_PENDING);
        }
        wrapper.orderByDesc(FriendRequest::getId);

        Page<FriendRequest> result = friendRequestMapper.selectPage(new Page<>(safePage, safeSize), wrapper);
        return PageResult.of(result.getTotal(), safePage, safeSize,
                toRequestVOList(result.getRecords(), me));
    }

    /** 待处理申请数，给底部导航的红点用 */
    public long pendingCount() {
        Long me = UserContext.requireUserId();
        Long count = friendRequestMapper.selectCount(Wrappers.<FriendRequest>lambdaQuery()
                .eq(FriendRequest::getToUserId, me)
                .eq(FriendRequest::getStatus, REQ_PENDING));
        return count == null ? 0 : count;
    }

    @Transactional
    public void acceptRequest(Long requestId) {
        Long me = UserContext.requireUserId();
        FriendRequest request = requirePendingRequest(requestId, me, true);

        int rows = friendRequestMapper.update(null, Wrappers.<FriendRequest>lambdaUpdate()
                .eq(FriendRequest::getId, requestId)
                .eq(FriendRequest::getStatus, REQ_PENDING)
                .set(FriendRequest::getStatus, REQ_ACCEPTED)
                .set(FriendRequest::getHandledAt, LocalDateTime.now()));
        if (rows == 0) {
            throw new BizException(ResultCode.FRIEND_REQUEST_NOT_FOUND);
        }

        link(me, request.getFromUserId());
        notificationService.push(request.getFromUserId(), NotificationService.TYPE_FRIEND_REQUEST,
                "好友申请已通过", "你们已经成为好友，可以开始私信了。",
                NotificationService.TARGET_USER, me, me);

        log.info("用户 {} 同意了好友申请 {}", me, requestId);
    }

    @Transactional
    public void rejectRequest(Long requestId) {
        Long me = UserContext.requireUserId();
        FriendRequest request = requirePendingRequest(requestId, me, true);

        int rows = friendRequestMapper.update(null, Wrappers.<FriendRequest>lambdaUpdate()
                .eq(FriendRequest::getId, requestId)
                .eq(FriendRequest::getStatus, REQ_PENDING)
                .set(FriendRequest::getStatus, REQ_REJECTED)
                .set(FriendRequest::getHandledAt, LocalDateTime.now()));
        if (rows == 0) {
            throw new BizException(ResultCode.FRIEND_REQUEST_NOT_FOUND);
        }
        notificationService.push(request.getFromUserId(), NotificationService.TYPE_FRIEND_REQUEST,
                "好友申请未通过", "对方暂时没有接受你的好友申请。",
                NotificationService.TARGET_USER, me, me);

        log.info("用户 {} 拒绝了好友申请 {}", me, requestId);
    }

    private FriendRequest requirePendingRequest(Long requestId, Long me, boolean mustBeInbound) {
        FriendRequest request = friendRequestMapper.selectById(requestId);
        if (request == null) {
            throw new BizException(ResultCode.FRIEND_REQUEST_NOT_FOUND);
        }
        if (mustBeInbound && !me.equals(request.getToUserId())) {
            throw new BizException(ResultCode.FORBIDDEN, "只能处理发给自己的好友申请");
        }
        if (request.getStatus() == null || request.getStatus() != REQ_PENDING) {
            throw new BizException(ResultCode.FRIEND_REQUEST_NOT_FOUND);
        }
        return request;
    }

    /* ================================================================== */
    /* 好友列表与备注                                                     */
    /* ================================================================== */

    public PageResult<FriendVO> listFriends(String groupName, long page, long size) {
        Long me = UserContext.requireUserId();
        long safePage = Math.max(page, 1);
        long safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);

        LambdaQueryWrapper<Friendship> wrapper = Wrappers.<Friendship>lambdaQuery()
                .eq(Friendship::getUserId, me);
        if (StringUtils.hasText(groupName)) {
            wrapper.eq(Friendship::getGroupName, groupName.trim());
        }
        // 按分组、备注名排序，备注为空时 MySQL 升序会把 null 排在最前，用昵称兜底在装配阶段完成
        wrapper.orderByAsc(Friendship::getGroupName).orderByAsc(Friendship::getRemark);

        Page<Friendship> result = friendshipMapper.selectPage(new Page<>(safePage, safeSize), wrapper);
        return PageResult.of(result.getTotal(), safePage, safeSize, toFriendVOList(result.getRecords()));
    }

    /** 修改备注名与分组 */
    @Transactional
    public void updateFriend(Long friendId, FriendUpdateRequest req) {
        Long me = UserContext.requireUserId();
        Friendship friendship = friendshipMapper.selectOne(Wrappers.<Friendship>lambdaQuery()
                .eq(Friendship::getUserId, me)
                .eq(Friendship::getFriendId, friendId)
                .last("limit 1"));
        if (friendship == null) {
            throw new BizException(ResultCode.NOT_FRIEND);
        }
        if (StringUtils.hasText(req.getRemark())) {
            friendship.setRemark(req.getRemark().trim());
        }
        if (StringUtils.hasText(req.getGroupName())) {
            friendship.setGroupName(req.getGroupName().trim());
        }
        friendshipMapper.updateById(friendship);
        log.info("用户 {} 更新好友 {} 的备注/分组", me, friendId);
    }

    /** 删除好友：双方各删一行 */
    @Transactional
    public void removeFriend(Long friendId) {
        Long me = UserContext.requireUserId();
        if (!isFriend(me, friendId)) {
            throw new BizException(ResultCode.NOT_FRIEND);
        }
        unlink(me, friendId);
        log.info("用户 {} 删除好友 {}", me, friendId);
    }

    /* ================================================================== */
    /* 关系查询                                                           */
    /* ================================================================== */

    public RelationVO relation(Long targetId) {
        Long me = UserContext.requireUserId();
        RelationVO vo = new RelationVO();
        vo.setTargetUserId(targetId);
        if (Objects.equals(me, targetId)) {
            vo.setStatus("self");
            vo.setStatusText("这是你自己");
            vo.setMutualFriendCount(0L);
            return vo;
        }
        User target = userMapper.selectById(targetId);
        if (target == null) {
            throw new BizException(ResultCode.NOT_FOUND, "该用户不存在");
        }
        vo.setVerifyStatus(target.getVerifyStatus());
        vo.setMutualFriendCount((long) mutualFriendIds(me, targetId).size());

        if (isBlocked(me, targetId)) {
            vo.setStatus(RelationVO.BLOCKED);
        } else if (isBlocked(targetId, me)) {
            vo.setStatus(RelationVO.BLOCKED_ME);
        } else if (isFriend(me, targetId)) {
            vo.setStatus(RelationVO.FRIEND);
            vo.setFriend(true);
            Friendship ship = friendshipMapper.selectOne(Wrappers.<Friendship>lambdaQuery()
                    .eq(Friendship::getUserId, me)
                    .eq(Friendship::getFriendId, targetId)
                    .last("limit 1"));
            vo.setRemark(ship == null ? null : ship.getRemark());
        } else if (hasPendingRequest(me, targetId)) {
            vo.setStatus(RelationVO.REQUEST_SENT);
        } else if (hasPendingRequest(targetId, me)) {
            vo.setStatus(RelationVO.REQUEST_RECEIVED);
        } else {
            vo.setStatus(RelationVO.NONE);
        }
        vo.setFriend(RelationVO.FRIEND.equals(vo.getStatus()));
        vo.setStatusText(RelationVO.text(vo.getStatus()));
        return vo;
    }

    /** 共同好友名单（P2，个人主页展示入口） */
    public List<UserBriefVO> mutualFriends(Long targetId) {
        Long me = UserContext.requireUserId();
        List<Long> ids = mutualFriendIds(me, targetId);
        if (ids.isEmpty()) {
            return new ArrayList<>();
        }
        Map<Long, User> userMap = userMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(User::getId, u -> u));
        return ids.stream()
                .map(userMap::get)
                .filter(Objects::nonNull)
                .limit(MUTUAL_LIMIT)
                .map(UserBriefVO::of)
                .collect(Collectors.toList());
    }

    private List<Long> mutualFriendIds(Long me, Long other) {
        Set<Long> mine = friendIdSet(me);
        if (mine.isEmpty()) {
            return Collections.emptyList();
        }
        Set<Long> theirs = friendIdSet(other);
        return mine.stream().filter(theirs::contains).sorted().collect(Collectors.toList());
    }

    private Set<Long> friendIdSet(Long userId) {
        return friendshipMapper.selectList(Wrappers.<Friendship>lambdaQuery()
                        .eq(Friendship::getUserId, userId))
                .stream().map(Friendship::getFriendId).collect(Collectors.toSet());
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

    /** 我是否拉黑了对方（单向） */
    public boolean isBlocked(Long userId, Long otherId) {
        if (userId == null || otherId == null) {
            return false;
        }
        Long count = blockMapper.selectCount(Wrappers.<Block>lambdaQuery()
                .eq(Block::getUserId, userId)
                .eq(Block::getBlockUserId, otherId));
        return count != null && count > 0;
    }

    /** 任一方向存在拉黑即为真 */
    public boolean isBlockedEither(Long one, Long other) {
        return isBlocked(one, other) || isBlocked(other, one);
    }

    private boolean hasPendingRequest(Long from, Long to) {
        Long count = friendRequestMapper.selectCount(Wrappers.<FriendRequest>lambdaQuery()
                .eq(FriendRequest::getFromUserId, from)
                .eq(FriendRequest::getToUserId, to)
                .eq(FriendRequest::getStatus, REQ_PENDING));
        return count != null && count > 0;
    }

    /* ================================================================== */
    /* 黑名单                                                             */
    /* ================================================================== */

    @Transactional
    public void block(Long targetId) {
        Long me = UserContext.requireUserId();
        if (Objects.equals(me, targetId)) {
            throw new BizException(ResultCode.CANNOT_ADD_SELF, "不能拉黑自己");
        }
        if (userMapper.selectById(targetId) == null) {
            throw new BizException(ResultCode.NOT_FOUND, "该用户不存在");
        }
        try {
            Block block = new Block();
            block.setUserId(me);
            block.setBlockUserId(targetId);
            blockMapper.insert(block);
        } catch (DuplicateKeyException e) {
            // 重复拉黑视为成功，接口幂等
            log.debug("用户 {} 已拉黑过 {}", me, targetId);
        }
        // 拉黑连带解除好友关系
        if (isFriend(me, targetId)) {
            unlink(me, targetId);
        }
        log.info("用户 {} 拉黑 {}", me, targetId);
    }

    @Transactional
    public void unblock(Long targetId) {
        Long me = UserContext.requireUserId();
        blockMapper.delete(Wrappers.<Block>lambdaQuery()
                .eq(Block::getUserId, me)
                .eq(Block::getBlockUserId, targetId));
        log.info("用户 {} 解除拉黑 {}", me, targetId);
    }

    public List<FriendVO> blockList() {
        Long me = UserContext.requireUserId();
        List<Block> blocks = blockMapper.selectList(Wrappers.<Block>lambdaQuery()
                .eq(Block::getUserId, me)
                .orderByDesc(Block::getId));
        if (blocks.isEmpty()) {
            return new ArrayList<>();
        }
        List<Long> ids = blocks.stream().map(Block::getBlockUserId).collect(Collectors.toList());
        Map<Long, User> userMap = userMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(User::getId, u -> u));
        List<FriendVO> list = new ArrayList<>(blocks.size());
        for (Block block : blocks) {
            User user = userMap.get(block.getBlockUserId());
            if (user == null) {
                continue;
            }
            FriendVO vo = toFriendVO(user, null);
            vo.setSince(block.getCreatedAt());
            list.add(vo);
        }
        return list;
    }

    /* ================================================================== */
    /* 内部方法                                                           */
    /* ================================================================== */

    /** 双向建立好友关系 */
    private void link(Long one, Long other) {
        insertFriendship(one, other);
        insertFriendship(other, one);
    }

    private void insertFriendship(Long userId, Long friendId) {
        try {
            Friendship ship = new Friendship();
            ship.setUserId(userId);
            ship.setFriendId(friendId);
            ship.setGroupName(DEFAULT_GROUP);
            friendshipMapper.insert(ship);
        } catch (DuplicateKeyException e) {
            // 已经是好友，幂等
            log.debug("好友关系已存在：{} -> {}", userId, friendId);
        }
    }

    /** 双向删除好友关系 */
    private void unlink(Long one, Long other) {
        friendshipMapper.delete(Wrappers.<Friendship>lambdaQuery()
                .and(w -> w
                        .and(a -> a.eq(Friendship::getUserId, one).eq(Friendship::getFriendId, other))
                        .or(b -> b.eq(Friendship::getUserId, other).eq(Friendship::getFriendId, one))));
    }

    private List<FriendRequestVO> toRequestVOList(List<FriendRequest> requests, Long me) {
        return requests.stream().map(r -> toRequestVO(r, me)).collect(Collectors.toList());
    }

    private FriendRequestVO toRequestVO(FriendRequest request, Long me) {
        FriendRequestVO vo = new FriendRequestVO();
        vo.setId(request.getId());
        vo.setMessage(request.getMessage());
        vo.setStatus(request.getStatus());
        vo.setStatusText(FriendRequestVO.statusText(request.getStatus()));
        vo.setDirection(Objects.equals(me, request.getToUserId()) ? "in" : "out");
        vo.setCreatedAt(request.getCreatedAt());
        vo.setHandledAt(request.getHandledAt());

        boolean inbound = Objects.equals(me, request.getToUserId());
        Long otherId = inbound ? request.getFromUserId() : request.getToUserId();
        User other = otherId == null ? null : userMapper.selectById(otherId);
        UserBriefVO brief = UserBriefVO.of(other);
        if (inbound) {
            vo.setFromUser(brief);
        } else {
            vo.setToUser(brief);
        }
        return vo;
    }

    private List<FriendVO> toFriendVOList(List<Friendship> ships) {
        if (ships == null || ships.isEmpty()) {
            return new ArrayList<>();
        }
        Collection<Long> ids = ships.stream().map(Friendship::getFriendId).collect(Collectors.toSet());
        Map<Long, User> userMap = userMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(User::getId, u -> u));
        List<FriendVO> list = new ArrayList<>(ships.size());
        for (Friendship ship : ships) {
            User user = userMap.get(ship.getFriendId());
            if (user == null) {
                continue;
            }
            FriendVO vo = toFriendVO(user, ship);
            vo.setSince(ship.getCreatedAt());
            list.add(vo);
        }
        return list;
    }

    private FriendVO toFriendVO(User user, Friendship ship) {
        FriendVO vo = new FriendVO();
        vo.setUserId(user.getId());
        vo.setNickname(user.getNickname());
        vo.setAvatarUrl(user.getAvatarUrl());
        vo.setVerifyStatus(user.getVerifyStatus());
        vo.setCreditScore(user.getCreditScore());
        vo.setCollege(user.getCollege());
        vo.setMajor(user.getMajor());
        if (ship != null) {
            vo.setRemark(ship.getRemark());
            vo.setGroupName(ship.getGroupName());
        }
        vo.setDisplayName(StringUtils.hasText(vo.getRemark()) ? vo.getRemark() : user.getNickname());
        return vo;
    }
}
