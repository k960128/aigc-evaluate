package com.kant.llm.eval.knowledge.dto.resp;

import com.kant.llm.common.enums.RiskWordMatchTypeEnums;

/**
 * 风险词实体
 * 对应 knowledge_risk_word 表结构
 */
public record RiskWordEntity(
        Long id,
        Long riskDetailsId,
        String keyword,
        RiskWordMatchTypeEnums matchType
) {}