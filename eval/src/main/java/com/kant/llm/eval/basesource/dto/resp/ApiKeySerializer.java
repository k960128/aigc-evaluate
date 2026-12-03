package com.kant.llm.eval.basesource.dto.resp;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;

import java.io.IOException;

/**
 * 模型响应中的密钥统一输出固定遮罩，避免暴露任何密钥片段。
 */
public class ApiKeySerializer extends JsonSerializer<String> {

    public static final String MASKED_API_KEY = "******";

    @Override
    public void serialize(String value, JsonGenerator generator, SerializerProvider serializers) throws IOException {
        generator.writeString(value.isBlank() ? value : MASKED_API_KEY);
    }
}
