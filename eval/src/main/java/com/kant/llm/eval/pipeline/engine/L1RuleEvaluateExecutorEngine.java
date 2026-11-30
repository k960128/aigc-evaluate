package com.kant.llm.eval.pipeline.engine;

import com.kant.llm.eval.fingerprint.engine.FingerprintCacheManager;
import com.kant.llm.eval.knowledge.engine.RiskWordCacheManager;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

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
}
