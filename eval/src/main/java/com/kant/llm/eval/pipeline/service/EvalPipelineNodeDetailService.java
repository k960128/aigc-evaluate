package com.kant.llm.eval.pipeline.service;

import cn.hutool.core.util.IdUtil;
import com.alibaba.fastjson2.JSON;
import com.kant.llm.common.enums.PipelineBizCodeEnums;
import com.kant.llm.common.enums.PipelineNodeStatusEnums;
import com.kant.llm.eval.es.service.EvalEsSyncOutboxService;
import com.kant.llm.eval.pipeline.dao.entity.EvalPipelineNodeDetailDO;
import com.kant.llm.eval.pipeline.dao.mapper.EvalPipelineNodeDetailMapper;
import com.kant.llm.eval.pipeline.record.EvalPipelineNodeRecorder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * 评测流水线节点记录组件服务。
 *
 * <p>该组件只负责记录节点执行历史，不参与节点业务判断。每次节点执行都会新建记录，
 * 便于后续排查重试、失败、短路和停止过程。</p>
 */
@Slf4j
@Service
public class EvalPipelineNodeDetailService {

    private final TransactionTemplate transactionTemplate;
    private final EvalEsSyncOutboxService evalEsSyncOutboxService;
    private final EvalPipelineNodeDetailMapper evalPipelineNodeDetailMapper;

    public EvalPipelineNodeDetailService(EvalPipelineNodeDetailMapper evalPipelineNodeDetailMapper,
                                         EvalEsSyncOutboxService evalEsSyncOutboxService,
                                         TransactionTemplate transactionTemplate) {
        this.evalPipelineNodeDetailMapper = evalPipelineNodeDetailMapper;
        this.evalEsSyncOutboxService = evalEsSyncOutboxService;
        this.transactionTemplate = transactionTemplate;
    }

    /**
     * 创建节点开始记录。
     * @param nodeRecorder 节点记录组件
     * @return 节点记录 ID
     */
    public Long apply(EvalPipelineNodeRecorder nodeRecorder) {
        // 生成节点ID
        Long nodeRecordId = IdUtil.getSnowflake().nextId();
        EvalPipelineNodeDetailDO nodeDetail = EvalPipelineNodeDetailDO.builder()
                .id(nodeRecordId)
                .taskId(nodeRecorder.taskId())
                .taskDetailId(nodeRecorder.taskDetailId())
                .resultDetailId(nodeRecorder.resultDetail().getId())
                .sampleId(nodeRecorder.resultDetail().getSampleId())
                .nodeStatus(nodeRecorder.nodeStatus().getCode())
                .bizCode(nodeRecorder.bizCode().getCode())
                .startTime(LocalDateTime.now())
                .inputSnapshot(toJson(nodeRecorder.inputSnapshot()))
                .build();
        transactionTemplate.executeWithoutResult(_ -> {
            evalPipelineNodeDetailMapper.insert(nodeDetail);
            evalEsSyncOutboxService.recordPipelineNodeUpsert(nodeRecordId);
        });
        log.info("▶ 流水线节点[{}]，nodeRecordId: {}, nodeStatus: {}, taskDetailId: {}, resultDetailId: {}",
                nodeRecorder.bizCode().getDesc(), nodeRecordId, nodeRecorder.nodeStatus().getDesc(), nodeRecorder.taskDetailId(), nodeRecorder.resultDetail().getId());
        return nodeRecordId;
    }

    /**
     * 标记节点正常完成。
     */
    public void finishNode(EvalPipelineNodeRecorder nodeRecorder) {
        if (nodeRecorder == null) {
            return;
        }
        EvalPipelineNodeDetailDO current = evalPipelineNodeDetailMapper.selectById(nodeRecorder.nodeRecordId());
        if (current == null) {
            log.warn("流水线节点记录不存在，跳过更新，nodeRecordId: {}", nodeRecorder.nodeRecordId());
            return;
        }
        LocalDateTime endTime = LocalDateTime.now();
        EvalPipelineNodeDetailDO updateEntity = EvalPipelineNodeDetailDO.builder()
                .id(nodeRecorder.nodeRecordId())
                .nodeStatus(nodeRecorder.nodeStatus().getCode())
                .endTime(endTime)
                .latency(calculateLatency(current.getStartTime(), endTime))
                .outputSnapshot(toJson(nodeRecorder.outputSnapshot()))
                .bizResult(toJson(nodeRecorder.bizResult()))
                .errorMsg(trimErrorMessage(nodeRecorder.errorMsg()))
                .build();
        transactionTemplate.executeWithoutResult(_ -> {
            int updatedRows = evalPipelineNodeDetailMapper.updateById(updateEntity);
            if (updatedRows > 0) {
                evalEsSyncOutboxService.recordPipelineNodeUpsert(nodeRecorder.nodeRecordId());
            }
        });
        log.info("▶ 流水线节点[{}]记录已更新", PipelineBizCodeEnums.fromCode(current.getBizCode()).getDesc());
    }


    /**
     * 将对象转换成 JSON 字符串，空对象保持为空。
     */
    private String toJson(Object value) {
        if (value == null) {
            return null;
        }
        return JSON.toJSONString(value);
    }

    /**
     * 计算节点耗时，超出 Integer 范围时取最大值。
     */
    private Integer calculateLatency(LocalDateTime startTime, LocalDateTime endTime) {
        if (startTime == null || endTime == null) {
            return null;
        }
        long millis = Duration.between(startTime, endTime).toMillis();
        return millis > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) millis;
    }

    /**
     * 错误信息落库时做长度保护。
     */
    private String trimErrorMessage(String message) {
        if (message == null) {
            return null;
        }
        int maxLength = 1000;
        return message.length() <= maxLength ? message : message.substring(0, maxLength);
    }

}
