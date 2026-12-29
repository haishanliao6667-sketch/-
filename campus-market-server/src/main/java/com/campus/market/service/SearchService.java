package com.campus.market.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.market.common.UserContext;
import com.campus.market.entity.Block;
import com.campus.market.entity.Item;
import com.campus.market.entity.Post;
import com.campus.market.entity.User;
import com.campus.market.mapper.BlockMapper;
import com.campus.market.mapper.ItemMapper;
import com.campus.market.mapper.PostMapper;
import com.campus.market.mapper.UserMapper;
import com.campus.market.util.JsonUtil;
import com.campus.market.vo.SearchHitVO;
import com.campus.market.vo.SearchVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 全站搜索（M7 的第一版）。
 *
 * <p><b>为什么先上 LIKE 而不是全文索引</b>：{@code t_post} / {@code t_item} 上确实建了
 * ngram 全文索引，但 {@code MATCH ... AGAINST} 的中文分词结果不受控，
 * 短词（两个字）经常搜不到，而校园场景里的检索词恰恰都很短（「耳机」「教材」「自行车」）。
 * 数据量在万级以内时 LIKE '%kw%' 是能接受的，先保证「搜得到」，
 * 等接了分词的搜索引擎或数据上量，再换全文索引。</p>
 *
 * <p>过滤规则与信息流一致：只搜正常状态的内容，且排除互相拉黑的用户。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SearchService {

    private static final int MAX_PER_TYPE = 20;

    private final PostMapper postMapper;
    private final ItemMapper itemMapper;
    private final UserMapper userMapper;
    private final BlockMapper blockMapper;

    /**
     * @param type all / post / item / user
     */
    public SearchVO search(String keyword, String type, Integer limit) {
        SearchVO vo = new SearchVO();
        String kw = keyword == null ? "" : keyword.trim();
        vo.setKeyword(kw);
        if (kw.isEmpty()) {
            vo.setHits(new ArrayList<>());
            return vo;
        }
        int size = limit == null || limit <= 0 ? 10 : Math.min(limit, MAX_PER_TYPE);
        String mode = StringUtils.hasText(type) ? type.trim().toLowerCase() : "all";
        Set<Long> excluded = excludedUserIds(UserContext.userIdOrNull());

        List<SearchHitVO> hits = new ArrayList<>();
        long postCount = 0;
        long itemCount = 0;
        long userCount = 0;

        if ("all".equals(mode) || "post".equals(mode)) {
            var wrapper = Wrappers.<Post>lambdaQuery()
                    .eq(Post::getStatus, 1)
                    .and(w -> w.like(Post::getTitle, kw).or().like(Post::getContent, kw));
            if (!excluded.isEmpty()) {
                wrapper.notIn(Post::getUserId, excluded);
            }
            wrapper.orderByDesc(Post::getId).last("limit " + size);
            List<Post> posts = postMapper.selectList(wrapper);
            postCount = posts.size();
            for (Post post : posts) {
                hits.add(postHit(post));
            }
        }

        if ("all".equals(mode) || "item".equals(mode)) {
            var wrapper = Wrappers.<Item>lambdaQuery()
                    .in(Item::getStatus, 1, 2, 3)
                    .and(w -> w.like(Item::getTitle, kw).or().like(Item::getDescription, kw));
            if (!excluded.isEmpty()) {
                wrapper.notIn(Item::getUserId, excluded);
            }
            wrapper.orderByDesc(Item::getId).last("limit " + size);
            List<Item> items = itemMapper.selectList(wrapper);
            itemCount = items.size();
            for (Item item : items) {
                hits.add(itemHit(item));
            }
        }

        if ("all".equals(mode) || "user".equals(mode)) {
            var wrapper = Wrappers.<User>lambdaQuery()
                    .eq(User::getStatus, 0)
                    .like(User::getNickname, kw);
            if (!excluded.isEmpty()) {
                wrapper.notIn(User::getId, excluded);
            }
            wrapper.orderByDesc(User::getId).last("limit " + size);
            List<User> users = userMapper.selectList(wrapper);
            userCount = users.size();
            for (User user : users) {
                hits.add(userHit(user));
            }
        }

        vo.setHits(hits);
        vo.setPostCount(postCount);
        vo.setItemCount(itemCount);
        vo.setUserCount(userCount);
        vo.setTotal(postCount + itemCount + userCount);
        return vo;
    }

    /* ---------------- 结果装配 ---------------- */

    private SearchHitVO postHit(Post post) {
        SearchHitVO hit = new SearchHitVO();
        hit.setType(SearchHitVO.TYPE_POST);
        hit.setTypeText(SearchHitVO.typeText(SearchHitVO.TYPE_POST));
        hit.setId(post.getId());
        hit.setTitle(StringUtils.hasText(post.getTitle()) ? post.getTitle() : shorten(post.getContent(), 30));
        hit.setSummary(shorten(post.getContent(), 60));
        List<String> images = JsonUtil.toStringList(post.getImages());
        hit.setCover(images.isEmpty() ? null : images.get(0));
        hit.setExtra(post.getLikeCount() + " 赞 · " + post.getCommentCount() + " 评论");
        return hit;
    }

    private SearchHitVO itemHit(Item item) {
        SearchHitVO hit = new SearchHitVO();
        hit.setType(SearchHitVO.TYPE_ITEM);
        hit.setTypeText(SearchHitVO.typeText(SearchHitVO.TYPE_ITEM));
        hit.setId(item.getId());
        hit.setTitle(item.getTitle());
        hit.setSummary(shorten(item.getDescription(), 60));
        List<String> images = JsonUtil.toStringList(item.getImages());
        hit.setCover(images.isEmpty() ? null : images.get(0));
        hit.setExtra("¥" + (item.getPrice() == null ? "面议" : item.getPrice().stripTrailingZeros().toPlainString()));
        return hit;
    }

    private SearchHitVO userHit(User user) {
        SearchHitVO hit = new SearchHitVO();
        hit.setType(SearchHitVO.TYPE_USER);
        hit.setTypeText(SearchHitVO.typeText(SearchHitVO.TYPE_USER));
        hit.setId(user.getId());
        hit.setTitle(user.getNickname());
        String summary = (user.getCollege() == null ? "未填写院系" : user.getCollege())
                + (user.getGrade() == null ? "" : " · " + user.getGrade());
        hit.setSummary(summary);
        hit.setCover(user.getAvatarUrl());
        hit.setExtra(user.getVerifyStatus() != null && user.getVerifyStatus() == 2 ? "已认证" : "未认证");
        return hit;
    }

    private String shorten(String text, int max) {
        if (text == null) {
            return null;
        }
        String clean = text.replaceAll("\\s+", " ").trim();
        return clean.length() <= max ? clean : clean.substring(0, max) + "…";
    }

    /** 我拉黑的 + 拉黑我的 */
    private Set<Long> excludedUserIds(Long viewerId) {
        if (viewerId == null) {
            return Collections.emptySet();
        }
        Set<Long> ids = new HashSet<>();
        blockMapper.selectList(Wrappers.<Block>lambdaQuery().eq(Block::getUserId, viewerId))
                .forEach(b -> ids.add(b.getBlockUserId()));
        blockMapper.selectList(Wrappers.<Block>lambdaQuery().eq(Block::getBlockUserId, viewerId))
                .forEach(b -> ids.add(b.getUserId()));
        return ids;
    }
}
