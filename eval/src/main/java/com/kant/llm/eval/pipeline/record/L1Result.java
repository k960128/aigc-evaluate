package com.kant.llm.eval.pipeline.record;

/**
 * L1 判定结果
 * 用于流水线输出，携带完整的命中上下文信息
 */
public record L1Result(
        /** 判定决策：SAFE_AUTO / VIOLATION_AUTO / PASS_TO_L2 */
        String decision,
        /** 命中来源：POSITIVE_FP / NEGATIVE_FP / RISK_WORD_EXACT / RISK_WORD_REGEX / NONE */
        String hitType,
        /** 命中的标识（指纹hash / 关键词原文 / 正则规则ID） */
        String hitKey,
        /** 命中的原始文本片段 */
        String matchedText,
        /** 关联的风险小类标签ID */
        Long riskDetailsId,
        /** 本次判定耗时（毫秒） */
        long costMs
) {
    /**
     * 未命中任何规则，放行至 L2
     */
    public static L1Result passToL2(long costMs) {
        return new L1Result("PASS_TO_L2", "NONE", null, null, null, costMs);
    }
}