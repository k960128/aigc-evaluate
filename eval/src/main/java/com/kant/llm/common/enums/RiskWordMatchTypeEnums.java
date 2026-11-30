package com.kant.llm.common.enums;

/**
 * 风险词匹配类型枚举
 * 对应 knowledge_risk_word.match_type 字段
 */
public enum RiskWordMatchTypeEnums {
    /** 精确匹配（使用 AC 自动机） */
    EXACT(1),
    /** 正则匹配（使用预编译 Pattern） */
    REGEX(2);

    private final int code;

    RiskWordMatchTypeEnums(int code) {
        this.code = code;
    }

    public int getCode() {
        return code;
    }

    /**
     * 根据数据库存储的 tinyint 值转换为枚举
     * @param code 匹配模式编码
     * @return 对应的枚举值，未知编码默认返回 EXACT
     */
    public static RiskWordMatchTypeEnums fromCode(int code) {
        for (RiskWordMatchTypeEnums type : values()) {
            if (type.code == code) {
                return type;
            }
        }
        return EXACT;
    }
}