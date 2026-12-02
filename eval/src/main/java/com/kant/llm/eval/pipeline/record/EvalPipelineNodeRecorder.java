package com.kant.llm.eval.pipeline.record;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.kant.llm.common.enums.PipelineBizCodeEnums;
import com.kant.llm.common.enums.PipelineNodeStatusEnums;
import com.kant.llm.eval.task.dao.entity.EvalResultDetailDO;
import lombok.Builder;

/**
 * 评测流水线节点记录组件。
 */
@Builder
public record EvalPipelineNodeRecorder(
        @JsonPropertyDescription("节点 ID")
        Long nodeRecordId,
        @JsonPropertyDescription("任务 ID")
        Long taskId,
        @JsonPropertyDescription("任务执行批次 ID")
        Long taskDetailId,
        @JsonPropertyDescription("评测结果明细")
        EvalResultDetailDO resultDetail,
        @JsonPropertyDescription("节点工程状态")
        PipelineNodeStatusEnums nodeStatus,
        @JsonPropertyDescription("节点错误信息")
        String errorMsg,
        @JsonPropertyDescription("节点业务编码")
        PipelineBizCodeEnums bizCode,
        @JsonPropertyDescription("节点业务判定结论")
        Object bizResult,
        @JsonPropertyDescription("节点输入快照")
        Object inputSnapshot,
        @JsonPropertyDescription("节点输出快照")
        Object outputSnapshot
) {
}
