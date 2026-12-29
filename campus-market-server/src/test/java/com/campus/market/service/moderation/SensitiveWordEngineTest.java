package com.campus.market.service.moderation;

import com.campus.market.entity.SensitiveWord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 敏感词引擎单元测试。
 * <p>覆盖：分级命中、干扰符绕过、全角绕过、大小写绕过、后缀继承、误判控制。</p>
 */
class SensitiveWordEngineTest {

    private SensitiveWordEngine engine;

    private static SensitiveWord word(String text, int level) {
        SensitiveWord w = new SensitiveWord();
        w.setWord(text);
        w.setLevel(level);
        w.setEnabled(1);
        return w;
    }

    @BeforeEach
    void setUp() {
        engine = new SensitiveWordEngine(null);
        engine.build(List.of(
                word("代写", 3),
                word("代考", 3),
                word("包过", 3),
                word("先付款", 2),
                word("私下转账", 2),
                word("扫码进群", 2),
                word("加微信", 1),
                word("低价出", 1)
        ));
    }

    @Test
    @DisplayName("正常内容不应命中")
    void normalTextShouldNotHit() {
        SensitiveWordEngine.MatchResult r = engine.match("出售九成新《数据结构》教材，可小刀");
        assertFalse(r.hit(), "正常内容被误判");
        assertEquals(0, r.getMaxLevel());
    }

    @Test
    @DisplayName("拦截级词条应返回等级 3")
    void blockLevelWord() {
        SensitiveWordEngine.MatchResult r = engine.match("专业代写课程论文，包过");
        assertTrue(r.hit());
        assertEquals(3, r.getMaxLevel());
        assertTrue(r.getHits().contains("代写"));
        assertTrue(r.getHits().contains("包过"));
    }

    @Test
    @DisplayName("干扰符号插入不应绕过（代*写）")
    void shouldDefeatSymbolObfuscation() {
        SensitiveWordEngine.MatchResult r = engine.match("专业 代 * 写 论文");
        assertEquals(3, r.getMaxLevel(), "插入空格与星号后仍应命中");
    }

    @Test
    @DisplayName("全角字符不应绕过")
    void shouldDefeatFullWidth() {
        SensitiveWordEngine.MatchResult r = engine.match("代写");
        assertEquals(3, r.getMaxLevel());
    }

    @Test
    @DisplayName("大小写与英文混排不应绕过")
    void shouldDefeatCaseVariation() {
        SensitiveWordEngine.MatchResult r = engine.match("加微信ABC详聊");
        assertEquals(1, r.getMaxLevel());
        assertTrue(r.getHits().contains("加微信"));
    }

    @Test
    @DisplayName("多词命中时取最高等级")
    void shouldReturnMaxLevelAmongHits() {
        SensitiveWordEngine.MatchResult r = engine.match("加微信详聊，先付款再发货");
        assertTrue(r.getHits().contains("加微信"));
        assertTrue(r.getHits().contains("先付款"));
        assertEquals(2, r.getMaxLevel(), "同时命中提醒级与复审级时应取 2");
    }

    @Test
    @DisplayName("未命中时 hits 应为空集合")
    void noHitShouldReturnEmptyHits() {
        SensitiveWordEngine.MatchResult r = engine.match("求购一本考研数学复习全书");
        assertTrue(r.getHits().isEmpty());
    }

    @Test
    @DisplayName("停用的词条不参与匹配")
    void disabledWordShouldBeIgnored() {
        SensitiveWord disabled = word("测试违禁词", 3);
        disabled.setEnabled(0);
        engine.build(List.of(disabled));
        assertEquals(0, engine.match("这里有测试违禁词").getMaxLevel());
    }

    @Test
    @DisplayName("归一化：全角转半角、去除空白与干扰符")
    void normalizeTest() {
        assertEquals("abc123", SensitiveWordEngine.normalize("Ａ Ｂ Ｃ-1*2_3"));
        assertEquals("加微信", SensitiveWordEngine.normalize("加 微 信"));
        assertEquals("", SensitiveWordEngine.normalize("   "));
        assertEquals("", SensitiveWordEngine.normalize(null));
    }
}
