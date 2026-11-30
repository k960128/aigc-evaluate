package com.kant.llm.eval.fingerprint.dto.resp;

/**
 * 负向指纹实体
 * 对应 knowledge_negative_fingerprint 表结构
 */
public record NegativeFingerprintEntity(
        Long id,
        Long riskDetailsId,
        String fingerprintText,
        String normalizedHashValue
) {}