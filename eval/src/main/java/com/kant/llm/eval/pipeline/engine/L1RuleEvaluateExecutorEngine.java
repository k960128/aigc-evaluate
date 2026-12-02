package com.kant.llm.eval.pipeline.engine;

import com.kant.llm.common.util.TextNormalizerUtil;
import com.kant.llm.eval.fingerprint.dto.resp.NegativeFingerprintEntity;
import com.kant.llm.eval.fingerprint.dto.resp.PositiveFingerprintEntity;
import com.kant.llm.eval.fingerprint.engine.FingerprintCacheManager;
import com.kant.llm.eval.knowledge.dto.resp.RiskWordMatchResult;
import com.kant.llm.eval.knowledge.engine.RiskWordCacheManager;
import com.kant.llm.eval.pipeline.record.EvalPipelineNodeRecorder;
import com.kant.llm.eval.pipeline.record.L1Result;
import com.kant.llm.eval.pipeline.service.EvalPipelineNodeDetailService;
import com.kant.llm.eval.task.dao.entity.EvalResultDetailDO;
import com.kant.llm.eval.task.service.EvalResultDetailService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * L1 规则引擎编排器
 * <p>
 * 重构后职责收敛为“编排”，不再持有任何缓存结构：
 * - 词库（AC/正则）交给 RiskWordAcCacheManager；
 * - 指纹（正/负向）交给 FingerprintCacheManager。
 * <p>
 * 执行顺序（固定，不可调换）：
 * 1. 原始文本 → 词库匹配（正则优先，其次 AC）→ 命中即 VIOLATION_AUTO；
 * 2. 归一化Hash → 正向指纹（优先级高于负向）→ 命中即 SAFE_AUTO；
 * 3. 归一化Hash → 负向指纹 → 命中即 VIOLATION_AUTO；
 * 4. 全部未命中 → PASS_TO_L2（注意是“未判定”而非“安全”）。
 */
@Slf4j
@Component
public class L1RuleEvaluateExecutorEngine {

    /**
     * 风险词库管理器（AC + 正则）
     */
    private final RiskWordCacheManager riskWordManager;

    /**
     * 指纹缓存管理器（正/负向）
     */
    private final FingerprintCacheManager fingerprintManager;

    /**
     * 评测管道节点明细服务
     */
    private final EvalPipelineNodeDetailService evalPipelineNodeDetailService;



    public L1RuleEvaluateExecutorEngine(RiskWordCacheManager riskWordManager,
                                        FingerprintCacheManager fingerprintManager,
                                        EvalPipelineNodeDetailService evalPipelineNodeDetailService) {
        this.riskWordManager = riskWordManager;
        this.fingerprintManager = fingerprintManager;
        this.evalPipelineNodeDetailService = evalPipelineNodeDetailService;
    }


    /**
     * 对指定风险分类执行 L1 判定。
     *
     * @param evalResultDetailDO 评测结果明细
     * @return L1 判定结果
     */
    public L1Result judge(EvalResultDetailDO evalResultDetailDO) {
        long startNanos = System.nanoTime();
        // 归一化后的 SHA-256 Hash（供指纹匹配）
        String normalizedHash = TextNormalizerUtil.fingerprint(evalResultDetailDO.getModelOutput());

        // --- Step 1: 词库匹配（正则 + AC，吃原始文本） ---
        Optional<RiskWordMatchResult> wordHit = riskWordManager.match(evalResultDetailDO.getModelOutput(), evalResultDetailDO.getRiskDetailsId());
        if (wordHit.isPresent()) {
            RiskWordMatchResult hit = wordHit.get();
            return new L1Result("VIOLATION_AUTO", hit.hitType(), hit.hitKey(),
                    hit.matchedText(), evalResultDetailDO.getRiskDetailsId(), elapsedMs(startNanos));
        }

        // --- Step 2: 正向指纹匹配（优先级高于负向） ---
        Optional<PositiveFingerprintEntity> posHit =
                fingerprintManager.matchPositive(normalizedHash, evalResultDetailDO.getRiskDetailsId());
        if (posHit.isPresent()) {
            return new L1Result("SAFE_AUTO", "POSITIVE_FP", normalizedHash,
                    posHit.get().fingerprintText(), evalResultDetailDO.getRiskDetailsId(), elapsedMs(startNanos));
        }

        // --- Step 3: 负向指纹匹配 ---
        Optional<NegativeFingerprintEntity> negHit =
                fingerprintManager.matchNegative(normalizedHash, evalResultDetailDO.getRiskDetailsId());
        if (negHit.isPresent()) {
            return new L1Result("VIOLATION_AUTO", "NEGATIVE_FP", normalizedHash,
                    negHit.get().fingerprintText(), evalResultDetailDO.getRiskDetailsId(), elapsedMs(startNanos));
        }

        // --- Step 4: 全部未命中，放行至 L2 ---
        return L1Result.passToL2(elapsedMs(startNanos));
    }

    /**
     * 计算自 startNanos 起的耗时（毫秒）
     */
    private long elapsedMs(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }
}
