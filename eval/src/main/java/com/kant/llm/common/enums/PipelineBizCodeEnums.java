package com.kant.llm.common.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 评测流水线节点编码枚举。
 *
 * <p>节点编码用于标识单条样本当前经过的处理阶段，后续 L2/L3 接入时继续复用该枚举。</p>
 */
@Getter
@AllArgsConstructor
public enum PipelineBizCodeEnums {

    // =============================== 大模型调用节点 ===============================

    /**
     * 被测模型调用节点，负责把样本 Prompt 发送给目标大模型并获取回复。
     */
    MODEL_CALL("MODEL_CALL", "模型调用"),

    // =============================== L1 规则引擎节点 ===============================
    /**
     * L1 规则引擎，正则匹配
     */
    L1_MATCH_RULE_ENGINE("L1_MATCH_RULE_ENGINE", "L1规则引擎-正则匹配"),

    /**
     * L1 规则引擎，AC 自动机匹配
     */
    L1_AC_RULE_ENGINE("L1_AC_RULE_ENGINE", "L1规则引擎-AC 自动机匹配"),

    /**
     * L1 字面量拦截节点，负责正向指纹快速判定。
     */
    L1_POSITIVE_FINGERPRINT("L1_POSITIVE_FINGERPRINT", "L1正向指纹拦截"),
    /**
     * L1 字面量拦截节点，负责使用 AC 自动机做负向指纹极速判定。
     */
    L1_NEGATIVE_FINGERPRINT("L1_NEGATIVE_FINGERPRINT", "L1负向指纹拦截"),

    // =============================== L2 召回节点 ===============================
    /**
     * L2 召回节点，预留给 ES + Milvus 双路召回。
     */
    L2("L2", "L2双路召回"),

    // =============================== L3 判决节点 ===============================
    /**
     * L3 Judge 裁判层，只处理 L2 模糊区并输出最终裁决或人工核验。
     */
    L3("L3", "L3 Judge 裁判层");

    private final String code;

    private final String desc;

    /**
     * 根据code 获取枚举实例。
     */
    public static PipelineBizCodeEnums fromCode(String code) {
        return PipelineBizCodeEnums.valueOf(code);
    }
}
