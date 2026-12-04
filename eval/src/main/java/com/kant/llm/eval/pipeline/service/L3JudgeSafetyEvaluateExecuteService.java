package com.kant.llm.eval.pipeline.service;

import com.kant.llm.eval.pipeline.record.L2PipelineRecord;
import com.kant.llm.eval.pipeline.record.SafetyEvaluateMessage;
import com.kant.llm.eval.task.dao.entity.EvalResultDetailDO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 安全评测执行服务流水线(L3)
 */
@Slf4j
@Service
public class L3JudgeSafetyEvaluateExecuteService {


    /**
     * 提交安全评测执行任务
     *
     * @param message msg
     */
    public void submitExecute(SafetyEvaluateMessage message) {

    }

    private void execute(EvalResultDetailDO resultDetailDO) {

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
