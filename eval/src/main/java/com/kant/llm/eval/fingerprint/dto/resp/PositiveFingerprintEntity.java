package com.kant.llm.eval.fingerprint.dto.resp;

/**
 * 正向指纹实体
 * 对应 knowledge_positive_fingerprint 表结构
 */
public record PositiveFingerprintEntity(
        Long id,
        Long riskDetailsId,
        String fingerprintText,
        String normalizedHashValue
) {}
