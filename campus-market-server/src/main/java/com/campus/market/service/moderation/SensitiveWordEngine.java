package com.campus.market.service.moderation;

import com.campus.market.entity.SensitiveWord;
import com.campus.market.mapper.SensitiveWordMapper;
import jakarta.annotation.PostConstruct;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

/**
 * 敏感词匹配引擎（AC 自动机 / Aho-Corasick）。
 *
 * <p>为什么用 AC 自动机而不是逐个 {@code contains}：词库有成千上万条时，
 * 逐词匹配的复杂度是 O(词数 × 文本长度)；AC 自动机把词库预编译成状态机，
 * 一次扫描即可找出<b>全部</b>命中词，复杂度是 O(文本长度 + 命中数)。</p>
 *
 * <p>词库从数据库加载并缓存于内存，默认每 5 分钟热更新一次，
 * 管理员在后台改动词库后无需重启服务。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SensitiveWordEngine {

    private final SensitiveWordMapper sensitiveWordMapper;

    private volatile Node root = new Node();
    private volatile int wordCount = 0;

    /* ------------------------------------------------------------------ */

    /** 匹配结果：最高风险等级 + 命中的词 */
    @Data
    public static class MatchResult {
        /** 0 无命中；1 提醒；2 复审；3 拦截 */
        private final int maxLevel;
        private final Set<String> hits;

        public boolean hit() {
            return maxLevel > 0;
        }
    }

    private static final MatchResult NO_HIT = new MatchResult(0, Set.of());

    /** Trie 节点 */
    private static class Node {
        final Map<Character, Node> children = new HashMap<>(4);
        Node fail;
        /** 该节点结尾的词条等级，0 表示不是词尾 */
        int level = 0;
        String word;
    }

    /* ------------------------------------------------------------------ */

    @PostConstruct
    public void init() {
        reload();
    }

    /** 每 5 分钟热加载词库 */
    @Scheduled(fixedDelay = 300_000L, initialDelay = 300_000L)
    public void reload() {
        List<SensitiveWord> words = sensitiveWordMapper.selectList(null);
        build(words);
    }

    /** 构建状态机（包级可见，便于单元测试直接注入词表） */
    public synchronized void build(Collection<SensitiveWord> words) {
        Node newRoot = new Node();
        int count = 0;
        for (SensitiveWord w : words) {
            if (w.getEnabled() != null && w.getEnabled() == 0) {
                continue;
            }
            String word = normalize(w.getWord());
            if (word.isEmpty()) {
                continue;
            }
            Node cur = newRoot;
            for (char c : word.toCharArray()) {
                cur = cur.children.computeIfAbsent(c, k -> new Node());
            }
            // 同形词保留更高等级
            int level = w.getLevel() == null ? 1 : w.getLevel();
            if (level > cur.level) {
                cur.level = level;
                cur.word = w.getWord();
            }
            count++;
        }
        buildFailLinks(newRoot);
        this.root = newRoot;
        this.wordCount = count;
        log.info("敏感词引擎构建完成：{} 条词条，{} 个状态节点", count, countNodes(newRoot));
    }

    /** BFS 构建失配指针，使一次扫描即可命中所有出现位置 */
    private void buildFailLinks(Node root) {
        Queue<Node> queue = new ArrayDeque<>();
        root.fail = null;
        for (Node child : root.children.values()) {
            child.fail = root;
            queue.offer(child);
        }
        while (!queue.isEmpty()) {
            Node cur = queue.poll();
            for (Map.Entry<Character, Node> e : cur.children.entrySet()) {
                char c = e.getKey();
                Node child = e.getValue();
                Node fail = cur.fail;
                while (fail != null && !fail.children.containsKey(c)) {
                    fail = fail.fail;
                }
                child.fail = (fail == null) ? root : fail.children.get(c);
                // 若失配节点本身是词尾，则当前节点也应继承该命中（后缀为敏感词的情况）
                if (child.level < child.fail.level) {
                    child.level = child.fail.level;
                    child.word = child.fail.word;
                }
                queue.offer(child);
            }
        }
    }

    /**
     * 扫描文本，返回命中的词与最高等级。
     */
    public MatchResult match(String rawText) {
        if (rawText == null || rawText.isEmpty() || wordCount == 0) {
            return NO_HIT;
        }
        String text = normalize(rawText);
        Node cur = root;
        int maxLevel = 0;
        Set<String> hits = new LinkedHashSet<>();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            while (cur != root && !cur.children.containsKey(c)) {
                cur = cur.fail;
            }
            Node next = cur.children.get(c);
            cur = (next == null) ? root : next;
            if (cur.level > 0) {
                maxLevel = Math.max(maxLevel, cur.level);
                if (cur.word != null) {
                    hits.add(cur.word);
                }
            }
        }
        return hits.isEmpty() ? NO_HIT : new MatchResult(maxLevel, hits);
    }

    /**
     * 文本归一化，用于对抗常见的绕过手段：
     * 全角转半角、大小写统一、去掉空白与常见干扰符号（. * - _ 空格等）。
     */
    public static String normalize(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(text.length());
        for (char c : text.toCharArray()) {
            // 全角 ASCII 转半角
            if (c >= '\uFF01' && c <= '\uFF5E') {
                c = (char) (c - 0xFEE0);
            } else if (c == '\u3000') {
                c = ' ';
            }
            // 丢弃干扰字符
            if (c == ' ' || c == '\t' || c == '\n' || c == '\r'
                    || c == '.' || c == '*' || c == '-' || c == '_'
                    || c == '+' || c == '/' || c == '|' || c == '~') {
                continue;
            }
            sb.append(Character.toLowerCase(c));
        }
        return sb.toString();
    }

    public int getWordCount() {
        return wordCount;
    }

    private int countNodes(Node node) {
        int n = 1;
        for (Node child : node.children.values()) {
            n += countNodes(child);
        }
        return n;
    }

    /** 便于测试：返回当前所有词条 */
    public List<String> debugWords() {
        List<String> list = new ArrayList<>();
        collect(root, list);
        return list;
    }

    private void collect(Node node, List<String> out) {
        if (node.level > 0 && node.word != null) {
            out.add(node.word);
        }
        for (Node child : node.children.values()) {
            collect(child, out);
        }
    }
}
