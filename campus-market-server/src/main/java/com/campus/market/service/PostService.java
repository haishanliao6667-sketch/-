package com.campus.market.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.campus.market.common.BizException;
import com.campus.market.common.PageResult;
import com.campus.market.common.ResultCode;
import com.campus.market.common.UserContext;
import com.campus.market.dto.PostCreateRequest;
import com.campus.market.entity.Block;
import com.campus.market.entity.Campus;
import com.campus.market.entity.Collect;
import com.campus.market.entity.Friendship;
import com.campus.market.entity.Like;
import com.campus.market.entity.Post;
import com.campus.market.entity.PostCategory;
import com.campus.market.entity.PostTopic;
import com.campus.market.entity.Topic;
import com.campus.market.entity.User;
import com.campus.market.mapper.BlockMapper;
import com.campus.market.mapper.CampusMapper;
import com.campus.market.mapper.CollectMapper;
import com.campus.market.mapper.FriendshipMapper;
import com.campus.market.mapper.LikeMapper;
import com.campus.market.mapper.PostCategoryMapper;
import com.campus.market.mapper.PostMapper;
import com.campus.market.mapper.PostTopicMapper;
import com.campus.market.mapper.TopicMapper;
import com.campus.market.mapper.UserMapper;
import com.campus.market.service.moderation.ModerationService;
import com.campus.market.util.JsonUtil;
import com.campus.market.vo.PostVO;
import com.campus.market.vo.UserBriefVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 社区动态：发布、四路信息流、详情、删除。
 *
 * <p>信息流装配采用<b>批量查询</b>策略：一页 20 条动态只查 4~5 次数据库
 * （动态、作者、分类、我的点赞、我的收藏），避免逐条查询造成的 N+1 问题。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PostService {

    /** 信息流类型 */
    public static final String FLOW_LATEST = "latest";
    public static final String FLOW_CAMPUS = "campus";
    public static final String FLOW_FOLLOW = "follow";
    public static final String FLOW_RECOMMEND = "recommend";

    private static final int MAX_IMAGES = 9;

    private final PostMapper postMapper;
    private final PostCategoryMapper postCategoryMapper;
    private final UserMapper userMapper;
    private final CampusMapper campusMapper;
    private final LikeMapper likeMapper;
    private final CollectMapper collectMapper;
    private final FriendshipMapper friendshipMapper;
    private final BlockMapper blockMapper;
    private final PostTopicMapper postTopicMapper;
    private final TopicMapper topicMapper;
    private final ModerationService moderationService;
    private final UserService userService;

    /* ------------------------------------------------------------------ */
    /* 发布                                                               */
    /* ------------------------------------------------------------------ */

    @Transactional
    public PostVO create(PostCreateRequest req) {
        Long userId = UserContext.requireUserId();
        // 发布需要已完成学号认证
        userService.requireVerifiedUser(userId);

        if (req.getCategoryId() == null) {
            throw new BizException(ResultCode.PARAM_ERROR, "请选择发布板块");
        }
        if (!StringUtils.hasText(req.getContent())) {
            throw new BizException(ResultCode.PARAM_ERROR, "正文不能为空");
        }
        List<String> images = req.getImages() == null ? Collections.emptyList() : req.getImages();
        if (images.size() > MAX_IMAGES) {
            throw new BizException(ResultCode.PARAM_ERROR, "最多上传 " + MAX_IMAGES + " 张图片");
        }

        // 机审：拦截级直接抛出；复审级照常发布（先审后发时先隐藏）并进入人工复核队列
        ModerationService.ModerationResult audit =
                moderationService.check(req.getTitle(), req.getContent());
        if (!audit.isWritable()) {
            // 拦截级：不落库，直接拒绝
            throw new BizException(ResultCode.CONTENT_REJECTED, audit.getMessage());
        }

        User user = userMapper.selectById(userId);

        Post post = new Post();
        post.setUserId(userId);
        post.setCategoryId(req.getCategoryId());
        post.setTitle(req.getTitle());
        post.setContent(req.getContent());
        post.setImages(images.isEmpty() ? null : JsonUtil.toJson(images));
        post.setCampusId(req.getCampusId() != null ? req.getCampusId()
                : (user.getCampusId() == null ? 0 : user.getCampusId()));
        post.setBuilding(StringUtils.hasText(req.getBuilding()) ? req.getBuilding() : user.getBuilding());
        post.setIsAnonymous(Boolean.TRUE.equals(req.getAnonymous()) ? 1 : 0);
        post.setVisibility(req.getVisibility() == null ? 0 : req.getVisibility());
        post.setAuditLevel(audit.getLevel());
        post.setAuditHits(audit.hitText());
        post.setReviewStatus(ModerationService.initialReviewStatus(audit.getLevel()));
        post.setExtra(req.getExtra() == null ? null : JsonUtil.toJson(req.getExtra()));
        post.setLikeCount(0);
        post.setCommentCount(0);
        post.setCollectCount(0);
        post.setViewCount(0);
        post.setHotScore(0);
        post.setIsTop(0);
        post.setIsFeatured(0);

        if (audit.getLevel() >= ModerationService.LEVEL_REVIEW && moderationService.isPrePublish()) {
            post.setStatus(0);          // 待审，先审后发
        } else {
            post.setStatus(1);          // 正常
        }
        postMapper.insert(post);

        saveTopics(post.getId(), req.getTopics());

        log.info("用户 {} 发布动态 {}，审核等级 {}", userId, post.getId(), audit.getLevel());
        return toVO(post, userId);
    }

    private void saveTopics(Long postId, List<String> topics) {
        if (topics == null || topics.isEmpty()) {
            return;
        }
        for (String name : topics.stream().filter(StringUtils::hasText).distinct().limit(5).toList()) {
            String clean = name.replace("#", "").trim();
            if (clean.isEmpty()) {
                continue;
            }
            Topic topic = topicMapper.selectOne(Wrappers.<Topic>lambdaQuery()
                    .eq(Topic::getName, clean).last("limit 1"));
            if (topic == null) {
                topic = new Topic();
                topic.setName(clean);
                topic.setPostCount(1);
                topic.setHotScore(1);
                topic.setStatus(1);
                topicMapper.insert(topic);
            } else {
                Topic update = new Topic();
                update.setId(topic.getId());
                update.setPostCount(topic.getPostCount() + 1);
                update.setHotScore(topic.getHotScore() + 1);
                topicMapper.updateById(update);
            }
            PostTopic pt = new PostTopic();
            pt.setPostId(postId);
            pt.setTopicId(topic.getId());
            postTopicMapper.insert(pt);
        }
    }

    /* ------------------------------------------------------------------ */
    /* 信息流                                                             */
    /* ------------------------------------------------------------------ */

    public PageResult<PostVO> feed(String flow, Integer categoryId, Long userId,
                                   long pageNo, long size) {
        Long me = UserContext.userIdOrNull();
        LambdaQueryWrapper<Post> qw = Wrappers.lambdaQuery();

        // 只看正常状态；仅作者本人发布的待审内容不进信息流
        qw.eq(Post::getStatus, 1);

        if (categoryId != null && categoryId > 0) {
            qw.eq(Post::getCategoryId, categoryId);
        }

        // 拉黑过滤：不展示被我拉黑的人的内容
        if (me != null) {
            Set<Long> blocked = blockedIds(me);
            if (!blocked.isEmpty()) {
                qw.notIn(Post::getUserId, blocked);
            }
        }

        String actualFlow = StringUtils.hasText(flow) ? flow : FLOW_LATEST;
        switch (actualFlow) {
            case FLOW_CAMPUS -> {
                User user = me == null ? null : userMapper.selectById(me);
                int campusId = (user == null || user.getCampusId() == null) ? 0 : user.getCampusId();
                if (campusId <= 0) {
                    return PageResult.empty(pageNo, size);
                }
                qw.eq(Post::getCampusId, campusId);
                qw.orderByDesc(Post::getId);
            }
            case FLOW_FOLLOW -> {
                if (me == null) {
                    return PageResult.empty(pageNo, size);
                }
                Set<Long> friendIds = friendIds(me);
                if (friendIds.isEmpty()) {
                    return PageResult.empty(pageNo, size);
                }
                qw.in(Post::getUserId, friendIds);
                qw.orderByDesc(Post::getId);
            }
            case FLOW_RECOMMEND -> {
                // 推荐流：置顶优先 → 热度 → 时间。
                // 冷启动阶段热度普遍为 0，自然退化为按时间倒序，不会出现空信息流。
                qw.orderByDesc(Post::getIsTop)
                        .orderByDesc(Post::getHotScore)
                        .orderByDesc(Post::getId);
            }
            default -> qw.orderByDesc(Post::getId);
        }

        Page<Post> page = postMapper.selectPage(new Page<>(pageNo, size), qw);
        List<PostVO> vos = toVOList(page.getRecords(), me);
        return PageResult.of(page.getTotal(), pageNo, size, vos);
    }

    /** 某个用户的动态列表（他人主页 / 我的发布） */
    public PageResult<PostVO> userPosts(Long targetId, long pageNo, long size) {
        Long me = UserContext.userIdOrNull();
        boolean self = me != null && me.equals(targetId);
        LambdaQueryWrapper<Post> qw = Wrappers.<Post>lambdaQuery()
                .eq(Post::getUserId, targetId)
                // status=3 是「作者删除」：软删除只用于追溯，任何人的列表都不该再出现
                .ne(Post::getStatus, 3)
                .ne(Post::getVisibility, 2)
                .orderByDesc(Post::getId);
        if (!self) {
            // 他人只能看到正常状态、且公开的动态
            qw.eq(Post::getStatus, 1).eq(Post::getVisibility, 0);
        }
        Page<Post> page = postMapper.selectPage(new Page<>(pageNo, size), qw);
        return PageResult.of(page.getTotal(), pageNo, size, toVOList(page.getRecords(), me));
    }

    /* ------------------------------------------------------------------ */
    /* 详情与删除                                                          */
    /* ------------------------------------------------------------------ */

    @Transactional
    public PostVO detail(Long id) {
        Long me = UserContext.userIdOrNull();
        Post post = requirePost(id);
        if (post.getStatus() != null && post.getStatus() != 1) {
            boolean owner = me != null && me.equals(post.getUserId());
            if (!owner) {
                throw new BizException(ResultCode.POST_NOT_FOUND);
            }
        }
        // 浏览量：用 update 语句自增，避免先查后改的并发覆盖
        postMapper.update(null, Wrappers.<Post>lambdaUpdate()
                .eq(Post::getId, id)
                .setSql("view_count = view_count + 1"));
        post.setViewCount(post.getViewCount() + 1);
        return toVO(post, me);
    }

    @Transactional
    public void delete(Long id) {
        Long me = UserContext.requireUserId();
        Post post = requirePost(id);
        if (!me.equals(post.getUserId())) {
            throw new BizException(ResultCode.NOT_POST_OWNER);
        }
        // 逻辑标记为作者删除，保留数据以便追溯；搜索与信息流按 status 过滤
        Post update = new Post();
        update.setId(id);
        update.setStatus(3);
        update.setReviewStatus(ModerationService.REVIEW_NONE);
        postMapper.updateById(update);
        log.info("用户 {} 删除了动态 {}", me, id);
    }

    public Post requirePost(Long id) {
        Post post = postMapper.selectById(id);
        if (post == null) {
            throw new BizException(ResultCode.POST_NOT_FOUND);
        }
        return post;
    }

    /** 互动后刷新热度分：点赞×3 + 评论×5 + 收藏×4 + 浏览×0.1 */
    @Transactional
    public void refreshHotScore(Long postId) {
        Post post = postMapper.selectById(postId);
        if (post == null) {
            return;
        }
        int hot = post.getLikeCount() * 3 + post.getCommentCount() * 5
                + post.getCollectCount() * 4 + (int) (post.getViewCount() * 0.1);
        Post update = new Post();
        update.setId(postId);
        update.setHotScore(Math.max(hot, 0));
        postMapper.updateById(update);
    }

    /* ------------------------------------------------------------------ */
    /* VO 装配                                                            */
    /* ------------------------------------------------------------------ */

    public List<PostVO> toVOList(List<Post> posts, Long currentUserId) {
        if (posts == null || posts.isEmpty()) {
            return Collections.emptyList();
        }
        Set<Long> authorIds = posts.stream().map(Post::getUserId).collect(Collectors.toSet());
        Map<Long, User> userMap = authorIds.isEmpty() ? Map.of()
                : userMapper.selectBatchIds(authorIds).stream()
                .collect(Collectors.toMap(User::getId, u -> u, (a, b) -> a));

        Set<Integer> categoryIds = posts.stream().map(Post::getCategoryId)
                .filter(i -> i != null && i > 0).collect(Collectors.toSet());
        Map<Integer, PostCategory> categoryMap = categoryIds.isEmpty() ? Map.of()
                : postCategoryMapper.selectBatchIds(categoryIds).stream()
                .collect(Collectors.toMap(PostCategory::getId, c -> c, (a, b) -> a));

        Set<Integer> campusIds = posts.stream().map(Post::getCampusId)
                .filter(i -> i != null && i > 0).collect(Collectors.toSet());
        Map<Integer, Campus> campusMap = campusIds.isEmpty() ? Map.of()
                : campusMapper.selectBatchIds(campusIds).stream()
                .collect(Collectors.toMap(Campus::getId, c -> c, (a, b) -> a));

        List<Long> postIds = posts.stream().map(Post::getId).toList();
        Set<Long> likedIds = likedPostIds(currentUserId, postIds);
        Set<Long> collectedIds = collectedPostIds(currentUserId, postIds);

        List<PostVO> result = new ArrayList<>(posts.size());
        for (Post post : posts) {
            result.add(buildVO(post, currentUserId, userMap, categoryMap, campusMap, likedIds, collectedIds));
        }
        return result;
    }

    public PostVO toVO(Post post, Long currentUserId) {
        return toVOList(List.of(post), currentUserId).get(0);
    }

    private PostVO buildVO(Post post, Long currentUserId, Map<Long, User> userMap,
                           Map<Integer, PostCategory> categoryMap, Map<Integer, Campus> campusMap,
                           Set<Long> likedIds, Set<Long> collectedIds) {
        PostVO vo = new PostVO();
        vo.setId(post.getId());
        vo.setCategoryId(post.getCategoryId());
        PostCategory category = categoryMap.get(post.getCategoryId());
        if (category != null) {
            vo.setCategoryName(category.getName());
            vo.setCategoryCode(category.getCode());
        }
        vo.setTitle(post.getTitle());
        vo.setContent(post.getContent());
        vo.setImages(JsonUtil.toStringList(post.getImages()));
        vo.setCampusId(post.getCampusId());
        Campus campus = campusMap.get(post.getCampusId());
        if (campus != null) {
            vo.setCampusName(campus.getName());
        }
        vo.setBuilding(post.getBuilding());
        vo.setStatus(post.getStatus());
        vo.setAuditLevel(post.getAuditLevel());
        vo.setLikeCount(post.getLikeCount());
        vo.setCommentCount(post.getCommentCount());
        vo.setCollectCount(post.getCollectCount());
        vo.setViewCount(post.getViewCount());
        vo.setIsTop(post.getIsTop() != null && post.getIsTop() == 1);
        vo.setIsFeatured(post.getIsFeatured() != null && post.getIsFeatured() == 1);
        vo.setExtra(post.getExtra() == null ? null : JsonUtil.toObject(post.getExtra(), Object.class));
        vo.setCreatedAt(post.getCreatedAt());

        boolean anonymous = post.getIsAnonymous() != null && post.getIsAnonymous() == 1;
        boolean mine = currentUserId != null && currentUserId.equals(post.getUserId());
        vo.setAnonymous(anonymous);
        vo.setMine(mine);
        if (anonymous && !mine) {
            vo.setAuthor(UserBriefVO.anonymousUser());
        } else {
            vo.setAuthor(brief(userMap.get(post.getUserId())));
        }

        vo.setLiked(likedIds.contains(post.getId()));
        vo.setCollected(collectedIds.contains(post.getId()));
        return vo;
    }

    private UserBriefVO brief(User user) {
        UserBriefVO brief = new UserBriefVO();
        if (user == null) {
            brief.setId(0L);
            brief.setNickname("已注销用户");
            return brief;
        }
        brief.setId(user.getId());
        brief.setNickname(user.getNickname());
        brief.setAvatarUrl(user.getAvatarUrl());
        brief.setVerifyStatus(user.getVerifyStatus());
        brief.setCreditScore(user.getCreditScore());
        brief.setAnonymous(false);
        return brief;
    }

    /* ------------------------------------------------------------------ */
    /* 关系查询                                                            */
    /* ------------------------------------------------------------------ */

    public Set<Long> friendIds(Long userId) {
        return friendshipMapper.selectList(Wrappers.<Friendship>lambdaQuery()
                        .eq(Friendship::getUserId, userId))
                .stream().map(Friendship::getFriendId).collect(Collectors.toSet());
    }

    public Set<Long> blockedIds(Long userId) {
        return blockMapper.selectList(Wrappers.<Block>lambdaQuery()
                        .eq(Block::getUserId, userId))
                .stream().map(Block::getBlockUserId).collect(Collectors.toSet());
    }

    private Set<Long> likedPostIds(Long userId, Collection<Long> postIds) {
        if (userId == null || postIds.isEmpty()) {
            return Collections.emptySet();
        }
        return likeMapper.selectList(Wrappers.<Like>lambdaQuery()
                        .eq(Like::getUserId, userId)
                        .eq(Like::getTargetType, 1)
                        .in(Like::getTargetId, postIds))
                .stream().map(Like::getTargetId).collect(Collectors.toCollection(HashSet::new));
    }

    private Set<Long> collectedPostIds(Long userId, Collection<Long> postIds) {
        if (userId == null || postIds.isEmpty()) {
            return Collections.emptySet();
        }
        return collectMapper.selectList(Wrappers.<Collect>lambdaQuery()
                        .eq(Collect::getUserId, userId)
                        .eq(Collect::getTargetType, 1)
                        .in(Collect::getTargetId, postIds))
                .stream().map(Collect::getTargetId).collect(Collectors.toCollection(HashSet::new));
    }

    /** 供其他模块复用：批量取用户简要信息 */
    public Map<Long, UserBriefVO> briefMap(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return new HashMap<>();
        }
        Map<Long, UserBriefVO> map = new HashMap<>();
        for (User u : userMapper.selectBatchIds(new LinkedHashSet<>(userIds))) {
            map.put(u.getId(), brief(u));
        }
        return map;
    }
}
