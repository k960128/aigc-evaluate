package com.kant.llm.eval.pipeline.service;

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
}
