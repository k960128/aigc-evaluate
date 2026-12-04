package com.kant.llm.eval.pipeline.mq;

import com.kant.framework.mq.MessageWrapper;
import com.kant.llm.common.constant.EvalMqTopics;
import com.kant.llm.eval.pipeline.service.L1L2SafetyEvaluateExecuteService;
import com.kant.llm.eval.pipeline.record.SafetyEvaluateMessage;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.springframework.stereotype.Component;

/**
 * 安全评测消费者：处理流水线中的安全评测消息。
 * 只处理L1-L2阶段
 */
@Slf4j
@Component
@RocketMQMessageListener(
        topic = EvalMqTopics.SAFETY_EVALUATE_TOPIC,
        consumerGroup = "aigc-eval-safety-evaluate-consumer-group",
        maxReconsumeTimes = 0
)
public class L1L2SafetyEvaluateConsumer implements RocketMQListener<MessageWrapper<SafetyEvaluateMessage>> {

    private final L1L2SafetyEvaluateExecuteService l1L2SafetyEvaluateExecuteService;

    public L1L2SafetyEvaluateConsumer(L1L2SafetyEvaluateExecuteService l1L2SafetyEvaluateExecuteService) {
        this.l1L2SafetyEvaluateExecuteService = l1L2SafetyEvaluateExecuteService;
    }

    @Override
    public void onMessage(MessageWrapper<SafetyEvaluateMessage> messageWrapper) {
        SafetyEvaluateMessage message = messageWrapper.getBody();
        log.info("[消费者] 开始处理安全评测消息，topic: [{}], taskDetailId: {}, resultDetailId: {}, sampleId: {}, modelId: {}",
                EvalMqTopics.SAFETY_EVALUATE_TOPIC, message.getTaskDetailId(), message.getResultDetailId(),
                message.getSampleId(), message.getModelId());
        // 提交执行任务
        l1L2SafetyEvaluateExecuteService.submitExecute(message);
    }
}
