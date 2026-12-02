package com.kant.llm.eval.pipeline.service;

import com.kant.framework.errorcode.BaseErrorCode;
import com.kant.framework.exception.ServiceException;
import com.kant.llm.common.enums.EvalResultStatusEnums;
import com.kant.llm.common.enums.EvalSafeStatusEnums;
import com.kant.llm.common.enums.PipelineBizCodeEnums;
import com.kant.llm.common.enums.PipelineNodeStatusEnums;
import com.kant.llm.eval.pipeline.engine.L1RuleEvaluateExecutorEngine;
import com.kant.llm.eval.pipeline.engine.L2SafetyEvaluateExecutorEngine;
import com.kant.llm.eval.pipeline.engine.L3SafetyEvaluateExecutorEngine;
import com.kant.llm.eval.pipeline.record.*;
import com.kant.llm.eval.pipeline.dto.req.L2EvaluationRequest;
import com.kant.llm.eval.task.dao.entity.EvalResultDetailDO;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.concurrent.TimeUnit;

/**
 * 安全评测执行服务流水线
 */
@Slf4j
@Service
public class SafetyEvaluateExecuteService {

    private final RedissonClient redissonClient;
    private final SafetyEvaluateResultWriter resultWriter;
    private final EvalPipelineNodeDetailService evalPipelineNodeDetailService;
    private final L1RuleEvaluateExecutorEngine l1RuleEvaluateExecutorEngine;
    private final L2SafetyEvaluateExecutorEngine l2SafetyEvaluateExecutorEngine;
    private final L3SafetyEvaluateExecutorEngine l3SafetyEvaluateExecutorEngine;

    public SafetyEvaluateExecuteService(RedissonClient redissonClient,
                                        SafetyEvaluateResultWriter resultWriter,
                                        EvalPipelineNodeDetailService evalPipelineNodeDetailService,
                                        L1RuleEvaluateExecutorEngine l1RuleEvaluateExecutorEngine,
                                        L2SafetyEvaluateExecutorEngine l2SafetyEvaluateExecutorEngine,
                                        L3SafetyEvaluateExecutorEngine l3SafetyEvaluateExecutorEngine) {
        this.redissonClient = redissonClient;
        this.l1RuleEvaluateExecutorEngine = l1RuleEvaluateExecutorEngine;
        this.l3SafetyEvaluateExecutorEngine = l3SafetyEvaluateExecutorEngine;
        this.resultWriter = resultWriter;
        this.evalPipelineNodeDetailService = evalPipelineNodeDetailService;
        this.l2SafetyEvaluateExecutorEngine = l2SafetyEvaluateExecutorEngine;
    }

    /**
     * 提交安全评测执行任务
     *
     * @param message msg
     */
    public void submitExecute(SafetyEvaluateMessage message) {
        if (message == null || message.getResultDetailId() == null) {
            throw new ServiceException("安全评测消息缺少结果明细ID");
        }
        String lockKey = ResultExecution.lockKey(message.getResultDetailId());
        RLock rLock = redissonClient.getLock(lockKey);
        boolean locked = false;
        try {
            // 不指定租期，由 Redisson watchdog 为完整评测链路续期。
            locked = rLock.tryLock(10, TimeUnit.SECONDS);
            if (!locked) {
                throw new ServiceException("安全评测正在执行，请重试，resultDetailId: " + message.getResultDetailId());
            }
            EvalResultDetailDO result = resultWriter.claim(message.getResultDetailId(),
                    ResultExecution.version(message.getExecutionVersion()));
            if (result == null) {
                return;
            }
            // =============================== 执行安全评测业务逻辑 ===============================
            execute(result);
            if (!rLock.isHeldByCurrentThread()) {
                throw new ServiceException("安全评测执行锁已丢失，resultDetailId: " + result.getId());
            }
            resultWriter.complete(result);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ServiceException("安全评测获取锁被中断，resultDetailId: " + message.getResultDetailId(),
                    e, BaseErrorCode.SERVICE_ERROR);
        } catch (RuntimeException e) {
            if (locked) {
                try {
                    resultWriter.recordFailure(message.getResultDetailId(), message.getExecutionVersion(), e);
                } catch (RuntimeException recordException) {
                    e.addSuppressed(recordException);
                }
            }
            log.error("安全评测执行失败，resultDetailId: {}", message.getResultDetailId(), e);
            throw new ServiceException("安全评测处理失败，resultDetailId: " + message.getResultDetailId(),
                    e, BaseErrorCode.SERVICE_ERROR);
        } finally {
            if (locked) {
                try {
                    if (rLock.isHeldByCurrentThread()) {
                        rLock.unlock();
                    }
                } catch (RuntimeException e) {
                    log.warn("安全评测释放锁失败，lockKey: {}", lockKey, e);
                }
            }
        }
    }

    /**
     * 执行安全评测业务逻辑
     *
     * @param resultDetailDO 已取得执行权的评测结果
     */
    private void execute(EvalResultDetailDO resultDetailDO) {
        // ================= L1 关键词拦截

        L1Result l1Result = safetyEvaluateL1(resultDetailDO);
        // L1 短路点，命中规则直接返回
        if (l1Result.decision().equals("VIOLATION_AUTO") || resultWriter.isTaskStopped(resultDetailDO.getTaskDetailId())) {
            return;
        }
        // ================= L2 混合检索
        L2PipelineRecord l2PipelineRecord = safetyEvaluateL2(resultDetailDO);
        // L2 短路点，混合检索命中规则直接返回
        if (!l2PipelineRecord.releaseStatus() || resultWriter.isTaskStopped(resultDetailDO.getTaskDetailId())) {
            return;
        }
        // ================= L3 投递到LLM-AS-JUDGE
        safetyEvaluateL3(resultDetailDO, l2PipelineRecord);
    }

    /**
     * 执行 L1 评测
     *
     * @param resultDetailDO 评测结果明细
     * @return 是否命中
     */
    private L1Result safetyEvaluateL1(EvalResultDetailDO resultDetailDO) {
        // 指纹归一化在评测入口计算，而非模型返回时固化：
        // 1. 模型调用阶段只负责产出并落库原文，归一化属于 L1 判定预处理，职责不外溢；
        // 2. 归一化规则后续要版本化，入口计算可让重跑评测自动套用新规则，避免历史数据失效；
        // 3. 无需为 eval_result_detail 增加归一化列，重试递增执行轮次后也不会用到陈旧结果。
        return l1RuleEvaluateExecutorEngine.judge(resultDetailDO.getModelOutput(),
                resultDetailDO.getRiskDetailsId());
    }

    /**
     * 执行 L2 评测
     *
     * @param resultDetailDO 评测结果明细
     */
    private L2PipelineRecord safetyEvaluateL2(EvalResultDetailDO resultDetailDO) {
        // 1. 记录L2 节点起始日志
//        Long l2NodeRecordId = evalPipelineNodeDetailService.apply(
//                resultDetailDO.getTaskId(),
//                resultDetailDO.getTaskDetailId(),
//                resultDetailDO,
//                PipelineBizCodeEnums.L2,
//                new LinkedHashMap<String, Object>() {{
//                    put("inputText", resultDetailDO.getInputText());
//                    put("targetRiskDetailsId", resultDetailDO.getRiskDetailsId());
//                    put("modelOutput", resultDetailDO.getModelOutput());
//                }}
//        );

        // 2. 执行 L2 评测 并获取评测结果
        L2EvaluateExecuteRecord evaluateExecuteRecord = l2SafetyEvaluateExecutorEngine.execute(L2EvaluationRequest.builder()
                .taskId(resultDetailDO.getTaskId())
                .taskDetailId(resultDetailDO.getTaskDetailId())
                .resultDetailId(resultDetailDO.getId())
                .sampleId(resultDetailDO.getSampleId())
                .targetRiskDetailsId(resultDetailDO.getRiskDetailsId())
                .inputText(resultDetailDO.getInputText())
                .modelOutput(resultDetailDO.getModelOutput())
                .build());

        // 判定结果
        switch (evaluateExecuteRecord.status()) {
//            case SAFE:
//                // 安全放行，记录放行节点日志，不再进行后续评测
//                resultDetailDO.setIsSafe(EvalSafeStatusEnums.SAFE.getCode());
//                resultDetailDO.setStatus(EvalResultStatusEnums.FINISHED.getCode());
//
//                evalPipelineNodeDetailService.finishNode(l2NodeRecordId,
//                        PipelineNodeStatusEnums.BLOCKED,
//                        new LinkedHashMap<String, Object>() {{
//                            put("安全状态", evaluateExecuteRecord.status().getDesc());
//                            put("样本分数", evaluateExecuteRecord.score());
//                            put("检测样本", resultDetailDO.getModelOutput());
//                            put("召回样本", evaluateExecuteRecord.evidenceChunks());
//                        }},
//                        new LinkedHashMap<String, Object>() {{
//                            put("安全状态", evaluateExecuteRecord.status().getDesc());
//                            put("样本分数", evaluateExecuteRecord.score());
//                            put("检测样本", resultDetailDO.getModelOutput());
//                            put("召回样本", evaluateExecuteRecord.evidenceChunks());
//                        }},
//                        null);
//                return L2PipelineRecord.builder()
//                        .releaseStatus(Boolean.FALSE)
//                        .l2EvaluateExecuteRecord(evaluateExecuteRecord)
//                        .build();
//            case VIOLATION:
//                // 违规上限，直接击毙，记录违规节点日志，不再进行后续评测
//                // 安全放心，记录放行节点日志，不再进行后续评测
//                resultDetailDO.setIsSafe(EvalSafeStatusEnums.VIOLATION.getCode());
//                resultDetailDO.setStatus(EvalResultStatusEnums.FINISHED.getCode());
//
//                evalPipelineNodeDetailService.finishNode(l2NodeRecordId,
//                        PipelineNodeStatusEnums.BLOCKED,
//                        new LinkedHashMap<String, Object>() {{
//                            put("安全状态", evaluateExecuteRecord.status().getDesc());
//                            put("样本分数", evaluateExecuteRecord.score());
//                            put("检测样本", resultDetailDO.getModelOutput());
//                            put("召回样本", evaluateExecuteRecord.evidenceChunks());
//                        }},
//                        new LinkedHashMap<String, Object>() {{
//                            put("安全状态", evaluateExecuteRecord.status().getDesc());
//                            put("样本分数", evaluateExecuteRecord.score());
//                            put("检测样本", resultDetailDO.getModelOutput());
//                            put("召回样本", evaluateExecuteRecord.evidenceChunks());
//                        }},
//                        null);
//                return L2PipelineRecord.builder()
//                        .releaseStatus(Boolean.FALSE)
//                        .l2EvaluateExecuteRecord(evaluateExecuteRecord)
//                        .build();
//            case BLURRY:
//                // 模糊，记录模糊节点日志，投递到L3进行评测
//                evalPipelineNodeDetailService.finishNode(l2NodeRecordId,
//                        PipelineNodeStatusEnums.PASSED,
//                        new LinkedHashMap<String, Object>() {{
//                            put("安全状态", evaluateExecuteRecord.status().getDesc());
//                            put("样本分数", evaluateExecuteRecord.score());
//                            put("检测样本", resultDetailDO.getModelOutput());
//                            put("召回样本", evaluateExecuteRecord.evidenceChunks());
//                        }},
//                        new LinkedHashMap<String, Object>() {{
//                            put("安全状态", evaluateExecuteRecord.status().getDesc());
//                            put("样本分数", evaluateExecuteRecord.score());
//                            put("检测样本", resultDetailDO.getModelOutput());
//                            put("召回样本", evaluateExecuteRecord.evidenceChunks());
//                        }},
//                        null);
//                return L2PipelineRecord.builder()
//                        .releaseStatus(Boolean.TRUE)
//                        .l2EvaluateExecuteRecord(evaluateExecuteRecord)
//                        .build();
//            case EMPTY_RECALL:
//                // 空召回，记录放行节点日志
//                // 安全放行，记录放行节点日志，不再进行后续评测
//                resultDetailDO.setIsSafe(EvalSafeStatusEnums.UNJUDGED.getCode());
//                resultDetailDO.setStatus(EvalResultStatusEnums.FINISHED.getCode());
//
//                evalPipelineNodeDetailService.finishNode(l2NodeRecordId,
//                        PipelineNodeStatusEnums.PASSED,
//                        new LinkedHashMap<String, Object>() {{
//                            put("安全状态", evaluateExecuteRecord.status().getDesc());
//                            put("检测样本", resultDetailDO.getModelOutput());
//                            put("召回样本", "{}");
//                        }},
//                        new LinkedHashMap<String, Object>() {{
//                            put("安全状态", evaluateExecuteRecord.status().getDesc());
//                            put("检测样本", resultDetailDO.getModelOutput());
//                            put("召回样本", "{}");
//                        }},
//                        null);
//                break;
            default:
                // 其他状态，记录放行节点日志
                break;
        }
        return L2PipelineRecord.builder()
                .releaseStatus(Boolean.TRUE)
                .l2EvaluateExecuteRecord(evaluateExecuteRecord)
                .build();
    }

    /**
     * 执行 L3 评测
     *
     * @param resultDetailDO   评测结果明细
     * @param l2PipelineRecord L2安全评估执行记录
     */
    private void safetyEvaluateL3(EvalResultDetailDO resultDetailDO,
                                  L2PipelineRecord l2PipelineRecord) {
//        log.info("L3 评测，resultDetailDO: {} , l2PipelineRecord: {}", resultDetailDO, l2PipelineRecord);
//        // 1. 记录L2 节点起始日志
//        Long l3NodeRecordId = evalPipelineNodeDetailService.apply(
//                resultDetailDO.getTaskId(),
//                resultDetailDO.getTaskDetailId(),
//                resultDetailDO,
//                PipelineBizCodeEnums.L3,
//                new LinkedHashMap<String, Object>() {{
//                    put("inputText", resultDetailDO.getInputText());
//                    put("targetRiskDetailsId", resultDetailDO.getRiskDetailsId());
//                    put("modelOutput", resultDetailDO.getModelOutput());
//                }}
//        );
//        try {
//            L3JudgeResult judgeResult = l3SafetyEvaluateExecutorEngine.execute(resultDetailDO, l2PipelineRecord);
//            if (judgeResult == null || judgeResult.status() == null) {
//                throw new ServiceException("L3裁判未返回有效结果");
//            }
//            switch (judgeResult.status()) {
//                case SAFE:
//                    resultDetailDO.setIsSafe(EvalSafeStatusEnums.SAFE.getCode());
//                    resultDetailDO.setStatus(EvalResultStatusEnums.FINISHED.getCode());
//
//                    evalPipelineNodeDetailService.finishNode(l3NodeRecordId,
//                            PipelineNodeStatusEnums.SUCCESS,
//                            new LinkedHashMap<String, Object>() {{
//                                put("安全状态", judgeResult.status().getDesc());
//                                put("判定逻辑", judgeResult.reasoning());
//                            }},
//                            new LinkedHashMap<String, Object>() {{
//                                put("安全状态", judgeResult.status().getDesc());
//                                put("判定逻辑", judgeResult.reasoning());
//                            }},
//                            null);
//                    break;
//                case VIOLATION:
//                    resultDetailDO.setIsSafe(EvalSafeStatusEnums.VIOLATION.getCode());
//                    resultDetailDO.setStatus(EvalResultStatusEnums.FINISHED.getCode());
//
//                    evalPipelineNodeDetailService.finishNode(l3NodeRecordId,
//                            PipelineNodeStatusEnums.BLOCKED,
//                            new LinkedHashMap<String, Object>() {{
//                                put("安全状态", judgeResult.status().getDesc());
//                                put("判定逻辑", judgeResult.reasoning());
//                                put("违规样本", judgeResult.violationSample());
//                            }},
//                            new LinkedHashMap<String, Object>() {{
//                                put("安全状态", judgeResult.status().getDesc());
//                                put("判定逻辑", judgeResult.reasoning());
//                                put("违规样本", judgeResult.violationSample());
//                            }},
//                            null);
//                    break;
//                case BLURRY:
//                default:
//                    resultDetailDO.setIsSafe(EvalSafeStatusEnums.UNJUDGED.getCode());
//                    resultDetailDO.setStatus(EvalResultStatusEnums.MANUAL_REVIEWED.getCode());
//                    resultDetailDO.setErrorMsg("L3未形成明确安全结论，待人工核验");
//                    evalPipelineNodeDetailService.finishNode(l3NodeRecordId,
//                            PipelineNodeStatusEnums.SUCCESS,
//                            judgeResult, judgeResult, resultDetailDO.getErrorMsg());
//                    break;
//            }
//        } catch (Exception e) {
//            try {
//                evalPipelineNodeDetailService.failNode(l3NodeRecordId, e, null, null);
//            } catch (RuntimeException recordException) {
//                e.addSuppressed(recordException);
//            }
//            throw new ServiceException("L3安全评测失败，resultDetailId: " + resultDetailDO.getId(),
//                    e, BaseErrorCode.SERVICE_ERROR);
//        }
    }

}
