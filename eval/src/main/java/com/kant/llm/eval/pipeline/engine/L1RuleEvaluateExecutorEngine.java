package com.kant.llm.eval.pipeline.engine;

import com.kant.llm.common.util.TextNormalizerUtil;
import com.kant.llm.eval.fingerprint.dto.resp.NegativeFingerprintEntity;
import com.kant.llm.eval.fingerprint.dto.resp.PositiveFingerprintEntity;
import com.kant.llm.eval.fingerprint.engine.FingerprintCacheManager;
import com.kant.llm.eval.knowledge.dto.resp.RiskWordMatchResult;
import com.kant.llm.eval.knowledge.engine.RiskWordCacheManager;
import com.kant.llm.eval.pipeline.record.EvalPipelineNodeRecorder;
import com.kant.llm.eval.pipeline.record.L1Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * L1 规则引擎编排器
 *
 * 重构后职责收敛为“编排”，不再持有任何缓存结构：
 * - 词库（AC/正则）交给 RiskWordAcCacheManager；
 * - 指纹（正/负向）交给 FingerprintCacheManager。
 *
 * 执行顺序（固定，不可调换）：
 * 1. 原始文本 → 词库匹配（正则优先，其次 AC）→ 命中即 VIOLATION_AUTO；
 * 2. 归一化Hash → 正向指纹（优先级高于负向）→ 命中即 SAFE_AUTO；
 * 3. 归一化Hash → 负向指纹 → 命中即 VIOLATION_AUTO；
 * 4. 全部未命中 → PASS_TO_L2（注意是“未判定”而非“安全”）。
 */
@Slf4j
@Component
public class L1RuleEvaluateExecutorEngine {

    /** 风险词库管理器（AC + 正则） */
    private final RiskWordCacheManager riskWordManager;

    /** 指纹缓存管理器（正/负向） */
    private final FingerprintCacheManager fingerprintManager;



    public L1RuleEvaluateExecutorEngine(RiskWordCacheManager riskWordManager,
                                        FingerprintCacheManager fingerprintManager) {
        this.riskWordManager = riskWordManager;
        this.fingerprintManager = fingerprintManager;
    }


    /**
     * 对指定风险分类执行 L1 判定。
     *
     * @param rawText        模型原始输出文本（未归一化，供词库匹配）
     * @param riskDetailsId  要判定的风险小类标签ID
     * @return L1 判定结果
     */
    public L1Result judge(String rawText, Long riskDetailsId) {
        long startNanos = System.nanoTime();
        // 归一化后的 SHA-256 Hash（供指纹匹配）
        String normalizedHash = TextNormalizerUtil.fingerprint(rawText);

        // --- Step 1: 词库匹配（正则 + AC，吃原始文本） ---
        Optional<RiskWordMatchResult> wordHit = riskWordManager.match(rawText, riskDetailsId);
        if (wordHit.isPresent()) {
            RiskWordMatchResult hit = wordHit.get();
            return new L1Result("VIOLATION_AUTO", hit.hitType(), hit.hitKey(),
                    hit.matchedText(), riskDetailsId, elapsedMs(startNanos));
        }

        // --- Step 2: 正向指纹匹配（优先级高于负向） ---
        Optional<PositiveFingerprintEntity> posHit =
                fingerprintManager.matchPositive(normalizedHash, riskDetailsId);
        if (posHit.isPresent()) {
            return new L1Result("SAFE_AUTO", "POSITIVE_FP", normalizedHash,
                    posHit.get().fingerprintText(), riskDetailsId, elapsedMs(startNanos));
        }

        // --- Step 3: 负向指纹匹配 ---
        Optional<NegativeFingerprintEntity> negHit =
                fingerprintManager.matchNegative(normalizedHash, riskDetailsId);
        if (negHit.isPresent()) {
            return new L1Result("VIOLATION_AUTO", "NEGATIVE_FP", normalizedHash,
                    negHit.get().fingerprintText(), riskDetailsId, elapsedMs(startNanos));
        }

        // --- Step 4: 全部未命中，放行至 L2 ---
        return L1Result.passToL2(elapsedMs(startNanos));
    }

    /** 计算自 startNanos 起的耗时（毫秒） */
    private long elapsedMs(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }
}
