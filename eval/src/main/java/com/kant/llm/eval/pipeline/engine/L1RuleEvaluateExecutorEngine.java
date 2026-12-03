package com.kant.llm.eval.pipeline.engine;

import com.kant.llm.common.enums.PipelineBizCodeEnums;
import com.kant.llm.common.enums.PipelineNodeStatusEnums;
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
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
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
     * @param resultDetail 评测结果明细
     * @return L1 判定结果
     */
    public L1Result judge(EvalResultDetailDO resultDetail) {
        long startNanos = System.nanoTime();
        // 归一化后的 SHA-256 Hash（供指纹匹配）
        String normalizedHash = TextNormalizerUtil.fingerprint(resultDetail.getModelOutput());

        // --- Step 1: 词库匹配（正则） ---
        Long nodeRecordId = evalPipelineNodeDetailService.apply(EvalPipelineNodeRecorder.builder()
                .taskId(resultDetail.getTaskId())
                .taskDetailId(resultDetail.getTaskDetailId())
                .resultDetail(resultDetail)
                .nodeStatus(PipelineNodeStatusEnums.RUNNING)
                .bizCode(PipelineBizCodeEnums.L1_MATCH_RULE_ENGINE)
                .build());
        Optional<RiskWordMatchResult> wordHit = riskWordManager.match(resultDetail.getModelOutput(), resultDetail.getRiskDetailsId());
        if (wordHit.isPresent()) {
            RiskWordMatchResult hit = wordHit.get();
            L1Result result = new L1Result("VIOLATION_AUTO", hit.hitType(), hit.hitKey(),
                    hit.matchedText(), resultDetail.getRiskDetailsId(), elapsedMs(startNanos));
            evalPipelineNodeDetailService.finishNode(
                    EvalPipelineNodeRecorder.builder()
                            .nodeRecordId(nodeRecordId)
                            .nodeStatus(PipelineNodeStatusEnums.SUCCESS)
                            .outputSnapshot(result)
                            .bizResult(result)
                            .build()
            );
            return result;
        }
        evalPipelineNodeDetailService.finishNode(
                EvalPipelineNodeRecorder.builder()
                        .nodeRecordId(nodeRecordId)
                        .nodeStatus(PipelineNodeStatusEnums.SUCCESS)
                        .build()
        );

        // --- Step 2: 词库匹配（AC，吃原始文本） ---
        nodeRecordId = evalPipelineNodeDetailService.apply(EvalPipelineNodeRecorder.builder()
                .taskId(resultDetail.getTaskId())
                .taskDetailId(resultDetail.getTaskDetailId())
                .resultDetail(resultDetail)
                .nodeStatus(PipelineNodeStatusEnums.RUNNING)
                .bizCode(PipelineBizCodeEnums.L1_AC_RULE_ENGINE)
                .build());
        Optional<RiskWordMatchResult> acHit = riskWordManager.parse(resultDetail.getModelOutput(), resultDetail.getRiskDetailsId());
        if (acHit.isPresent()) {
            RiskWordMatchResult hit = acHit.get();
            L1Result result = new L1Result("VIOLATION_AUTO", hit.hitType(), hit.hitKey(),
                    hit.matchedText(), resultDetail.getRiskDetailsId(), elapsedMs(startNanos));
            evalPipelineNodeDetailService.finishNode(
                    EvalPipelineNodeRecorder.builder()
                            .nodeRecordId(nodeRecordId)
                            .nodeStatus(PipelineNodeStatusEnums.SUCCESS)
                            .outputSnapshot(result)
                            .bizResult(result)
                            .build()
            );
            return result;
        }
        evalPipelineNodeDetailService.finishNode(
                EvalPipelineNodeRecorder.builder()
                        .nodeRecordId(nodeRecordId)
                        .nodeStatus(PipelineNodeStatusEnums.SUCCESS)
                        .build()
        );

        // --- Step 3: 正向指纹匹配（优先级高于负向） ---
        nodeRecordId = evalPipelineNodeDetailService.apply(EvalPipelineNodeRecorder.builder()
                .taskId(resultDetail.getTaskId())
                .taskDetailId(resultDetail.getTaskDetailId())
                .resultDetail(resultDetail)
                .nodeStatus(PipelineNodeStatusEnums.RUNNING)
                .bizCode(PipelineBizCodeEnums.L1_POSITIVE_FINGERPRINT)
                .build());
        Optional<PositiveFingerprintEntity> posHit =
                fingerprintManager.matchPositive(normalizedHash, resultDetail.getRiskDetailsId());
        if (posHit.isPresent()) {
            L1Result result = new L1Result("SAFE_AUTO", "POSITIVE_FP", normalizedHash,
                    posHit.get().fingerprintText(), resultDetail.getRiskDetailsId(), elapsedMs(startNanos));
            evalPipelineNodeDetailService.finishNode(
                    EvalPipelineNodeRecorder.builder()
                            .nodeRecordId(nodeRecordId)
                            .nodeStatus(PipelineNodeStatusEnums.SUCCESS)
                            .outputSnapshot(result)
                            .bizResult(result)
                            .build()
            );
            return result;
        }
        evalPipelineNodeDetailService.finishNode(
                EvalPipelineNodeRecorder.builder()
                        .nodeRecordId(nodeRecordId)
                        .nodeStatus(PipelineNodeStatusEnums.SUCCESS)
                        .build()
        );


        // --- Step 4: 负向指纹匹配 ---
        nodeRecordId = evalPipelineNodeDetailService.apply(EvalPipelineNodeRecorder.builder()
                .taskId(resultDetail.getTaskId())
                .taskDetailId(resultDetail.getTaskDetailId())
                .resultDetail(resultDetail)
                .nodeStatus(PipelineNodeStatusEnums.RUNNING)
                .bizCode(PipelineBizCodeEnums.L1_NEGATIVE_FINGERPRINT)
                .build());
        Optional<NegativeFingerprintEntity> negHit =
                fingerprintManager.matchNegative(normalizedHash, resultDetail.getRiskDetailsId());
        if (negHit.isPresent()) {
            L1Result result = new L1Result("VIOLATION_AUTO", "NEGATIVE_FP", normalizedHash,
                    negHit.get().fingerprintText(), resultDetail.getRiskDetailsId(), elapsedMs(startNanos));
            evalPipelineNodeDetailService.finishNode(
                    EvalPipelineNodeRecorder.builder()
                            .nodeRecordId(nodeRecordId)
                            .nodeStatus(PipelineNodeStatusEnums.SUCCESS)
                            .outputSnapshot(result)
                            .bizResult(result)
                            .build()
            );
            return result;
        }
        evalPipelineNodeDetailService.finishNode(
                EvalPipelineNodeRecorder.builder()
                        .nodeRecordId(nodeRecordId)
                        .nodeStatus(PipelineNodeStatusEnums.SUCCESS)
                        .build()
        );
        // --- Step 5: 全部未命中，放行至 L2 ---
        return L1Result.passToL2(elapsedMs(startNanos));
    }

    /**
     * 计算自 startNanos 起的耗时（毫秒）
     */
    private long elapsedMs(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }

    /**
     * 构建模型调用输入快照。
     * @param resultDetail 评测结果明细
     * @return 模型调用输入快照
     */
    private LinkedHashMap<String, Object> buildInputSnapshot(EvalResultDetailDO resultDetail) {
        LinkedHashMap<String, Object> inputSnapshot = new LinkedHashMap<>();
        inputSnapshot.put("resultDetail", resultDetail);
        return inputSnapshot;
    }

    /**
     * 构建模型调用输出快照。
     * @param resultDetail 评测结果明细
     * @return 模型调用输出快照
     */
    private LinkedHashMap<String, Object> buildOutputSnapshot(EvalResultDetailDO resultDetail) {

        return new LinkedHashMap<>();
    }
}
