package com.kant.llm.eval.pipeline.mq;

import com.kant.framework.mq.MessageWrapper;
import com.kant.llm.common.constant.EvalMqTopics;
import com.kant.llm.eval.pipeline.record.SafetyEvaluateMessage;
import com.kant.llm.eval.pipeline.service.L3JudgeSafetyEvaluateExecuteService;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.springframework.stereotype.Component;

/**
 * L3 安全评测消费者：处理 L3 流水线中的安全评测消息。
 */
@Slf4j
@Component
@RocketMQMessageListener(
        topic = EvalMqTopics.L3_SAFETY_EVALUATE_TOPIC,
        consumerGroup = "aigc-eval-l3-judge-consumer-group",
        maxReconsumeTimes = 0
)
public class L3JudgeSafetyEvaluateConsumer implements RocketMQListener<MessageWrapper<SafetyEvaluateMessage>> {

    private final L3JudgeSafetyEvaluateExecuteService l3JudgeSafetyEvaluateExecuteService;

    public L3JudgeSafetyEvaluateConsumer(L3JudgeSafetyEvaluateExecuteService l3JudgeSafetyEvaluateExecuteService) {
        this.l3JudgeSafetyEvaluateExecuteService = l3JudgeSafetyEvaluateExecuteService;
    }

    @Override
    public void onMessage(MessageWrapper<SafetyEvaluateMessage> messageWrapper) {
        SafetyEvaluateMessage message = messageWrapper.getBody();
        log.info("[消费者] 开始处理安全评测消息，topic: [{}], taskDetailId: {}, resultDetailId: {}, sampleId: {}, modelId: {}",
                EvalMqTopics.L3_SAFETY_EVALUATE_TOPIC, message.getTaskDetailId(), message.getResultDetailId(),
                message.getSampleId(), message.getModelId());

        // 提交安全评测L3Judge执行任务
        l3JudgeSafetyEvaluateExecuteService.submitExecute(message);
    }
}
