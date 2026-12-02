package com.kant.llm.eval.pipeline.dto.resp;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.datatype.jsr310.ser.LocalDateTimeSerializer;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 评测流水线节点日志响应对象。
 *
 * <p>用于返回单条样本在模型调用、L1、L2、L3 等节点上的执行历史和结构化结果。</p>
 */
@Data
@Builder
public class EvalPipelineNodeDetailVO {

    /** 主键ID */
    private Long id;

    /** 评测任务ID，对应 eval_task.id */
    private Long taskId;

    /** 任务执行批次ID，对应 eval_task_detail.id */
    private Long taskDetailId;

    /** 评测结果明细ID，对应 eval_result_detail.id */
    private Long resultDetailId;

    /** 数据集样本ID，对应 dataset_sample.id */
    private Long sampleId;

    // =================================纯工程状态域 (只对 MQ、调度器、JVM 负责) =================================
    /** 节点工程状态：PENDING-待执行, RUNNING-执行中, SUCCESS-代码无异常成功, FAILED-代码抛异常, SKIPPED-被短路跳过, CANCELLED-人工取消 */
    private String nodeStatus;

    /** 节点工程状态描述 */
    private String nodeStatusDesc;

    /**
     * 节点工程重试次数，配合 MQ 消费超时或大模型接口 502 重试
     */
    private Integer retryCount;

    /**
     * 节点工程异常堆栈(如 NPE、ReadTimeout)，业务拦截原因绝不能写在这里
     */
    private String errorMsg;

    // =================================局部业务结论域 (只对 安全专家、复盘追溯 负责) =================================

    /**
     * 本节点的业务编码
     */
    private String bizCode;

    /** 本节点的业务编码描述 */
    private String bizCodeDesc;

    /**
     * 本业务结论及核心证据：包含 decision(如SAFE/UNSAFE/EMPTY) 以及对应的特征词、锚点或LLM理由
     */
    private String bizResult;

    // ================================= 过程快照与监控域 (排障辅助) =================================

    /**
     * 节点输入快照(当前 Prompt 或多轮上下文)
     */
    private Object inputSnapshot;

    /**
     * 节点输出原始快照(如大模型的原始返回流/完整 JSON，兜底排查用)
     */
    private Object outputSnapshot;

    /** 节点开始时间 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime startTime;

    /** 节点结束时间 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime endTime;

    /**
     * 节点执行耗时(毫秒)
     */
    private Integer latency;

    /**
     * 节点执行锁版本号
     */
    private Integer lockVersion;

    /** 创建时间 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    /** 更新时间 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    /** 是否删除 */
    @TableLogic
    private Boolean deleted;
}
