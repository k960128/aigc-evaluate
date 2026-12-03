package com.kant.llm.eval.basesource.dto.req;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

/**
 * 模型连通性测试请求
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ModelConnectivityTestRequest {
    /** 模型ID */
    private Long modelId;
    /** 模型名称 */
    private String model;
    /** 模型URL */
    private String baseUrl;
    /** 应用密钥 */
    @ToString.Exclude
    private String apiKey;
    /** 厂商编码 */
    private String manufacturerCode;
}
