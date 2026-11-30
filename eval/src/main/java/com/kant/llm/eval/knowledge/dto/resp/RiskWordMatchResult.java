package com.kant.llm.eval.knowledge.dto.resp;

/**
 * 风险词库命中结果（由 RiskWordAcCacheManager 产出）
 * 仅描述“词库这一路命中了什么”，不含判定决策语义，
 * 决策语义由编排器 L1RuleEngine 统一转换为 L1Result。
 */
public record RiskWordMatchResult(
        /** 命中来源：RISK_WORD_EXACT / RISK_WORD_REGEX */
        String hitType,
        /** 命中的标识：精确词原文 或 正则规则ID */
        String hitKey,
        /** 命中的原始文本片段 */
        String matchedText,
        /** 命中的词库记录ID */
        Long wordId
) {}