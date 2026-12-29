package com.campus.market.service;

import org.springframework.stereotype.Service;

/**
 * 信用分计算。
 *
 * <p>严格实现开题报告 4.8 节给定的公式，保证「文档公式 = 代码实现」，答辩时可直接对照：</p>
 *
 * <pre>
 *   credit = 60 + 8×log2(成交次数+1) + 20×好评率 + 10×履约率
 *              − 15×违规次数 − 10×被举报成立次数
 * </pre>
 *
 * <p>设计要点：</p>
 * <ul>
 *   <li>成交次数取对数，避免刷单线性抬高分数；</li>
 *   <li>起点 60 分，与数据库 {@code credit_score} 默认值一致；</li>
 *   <li>结果收敛到 [0, 100]，防止负分或溢出。</li>
 * </ul>
 */
@Service
public class CreditScoreService {

    /** 基准分，与 t_user.credit_score 默认值一致 */
    public static final int BASE = 60;

    /** 成交次数权重（对数） */
    private static final double W_DEAL = 8.0;
    /** 好评率权重 */
    private static final double W_GOOD = 20.0;
    /** 履约率权重 */
    private static final double W_FULFILL = 10.0;
    /** 违规次数权重（扣分） */
    private static final double W_VIOLATE = 15.0;
    /** 被举报成立次数权重（扣分） */
    private static final double W_REPORT = 10.0;

    /**
     * 计算信用分。
     *
     * @param dealCount        成交次数
     * @param goodRate         好评率 0~1
     * @param fulfillRate      履约率 0~1
     * @param violateCount     违规次数
     * @param reportValidCount 被举报成立次数
     * @return 0~100 的整数信用分
     */
    public int compute(int dealCount, double goodRate, double fulfillRate,
                       int violateCount, int reportValidCount) {
        double deal = W_DEAL * (Math.log(Math.max(dealCount, 0) + 1) / Math.log(2));
        double score = BASE
                + deal
                + W_GOOD * clampRate(goodRate)
                + W_FULFILL * clampRate(fulfillRate)
                - W_VIOLATE * Math.max(violateCount, 0)
                - W_REPORT * Math.max(reportValidCount, 0);
        return (int) Math.round(Math.max(0, Math.min(100, score)));
    }

    /** 把比率收敛到 [0,1]，避免脏数据把分数带飞 */
    private double clampRate(double rate) {
        if (Double.isNaN(rate)) {
            return 0;
        }
        return Math.max(0, Math.min(1, rate));
    }
}
