package com.jarytech.nexus.modelgateway.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * SSE usage 累计解析器测试。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
class SseUsageAccumulatorTest {

    @Test
    void testParsesUsageChunkAndIgnoresOtherChunks() {
        SseUsageAccumulator accumulator = new SseUsageAccumulator(new ObjectMapper());
        accumulator.processLine("data: {\"choices\":[{\"delta\":{\"content\":\"你\"}}],\"usage\":null}");
        accumulator.processLine(": comment");
        accumulator.processLine("data: {\"choices\":[],\"usage\":{\"prompt_tokens\":12,\"completion_tokens\":34}}");
        accumulator.processLine("data: [DONE]");

        assertThat(accumulator.getPromptTokens()).isEqualTo(12);
        assertThat(accumulator.getCompletionTokens()).isEqualTo(34);
    }

    @Test
    void testStreamWithoutUsageLeavesTokensNull() {
        SseUsageAccumulator accumulator = new SseUsageAccumulator(new ObjectMapper());
        accumulator.processLine("data: {\"choices\":[{\"delta\":{\"content\":\"hi\"}}]}");
        accumulator.finish();

        assertThat(accumulator.getPromptTokens()).isNull();
        assertThat(accumulator.getCompletionTokens()).isNull();
    }

    @Test
    void testHandlesMultibyteCharactersSplitAcrossByteChunks() {
        SseUsageAccumulator accumulator = new SseUsageAccumulator(new ObjectMapper());
        String sse = "data: {\"choices\":[{\"delta\":{\"content\":\"华东地区销售总额\"}}]}\n\n"
                + "data: {\"choices\":[],\"usage\":{\"prompt_tokens\":5,\"completion_tokens\":9}}\n\n"
                + "data: [DONE]\n\n";
        byte[] bytes = sse.getBytes(StandardCharsets.UTF_8);

        // 每 3 个字节喂一次，强制在中文多字节字符中间切分
        for (int offset = 0; offset < bytes.length; offset += 3) {
            int length = Math.min(3, bytes.length - offset);
            accumulator.feed(bytes, offset, length);
        }
        accumulator.finish();

        assertThat(accumulator.getPromptTokens()).isEqualTo(5);
        assertThat(accumulator.getCompletionTokens()).isEqualTo(9);
    }

    @Test
    void testMalformedJsonLineIsIgnored() {
        SseUsageAccumulator accumulator = new SseUsageAccumulator(new ObjectMapper());
        accumulator.processLine("data: {broken");
        accumulator.processLine("data: {\"usage\":{\"prompt_tokens\":1,\"completion_tokens\":2}}");

        assertThat(accumulator.getPromptTokens()).isEqualTo(1);
        assertThat(accumulator.getCompletionTokens()).isEqualTo(2);
    }
}