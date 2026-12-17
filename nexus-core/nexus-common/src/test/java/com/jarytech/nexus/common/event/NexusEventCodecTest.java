package com.jarytech.nexus.common.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.jarytech.nexus.common.error.NexusErrorCode;

/**
 * 统一事件协议编解码与顺序约束测试。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
class NexusEventCodecTest {

    private final NexusEventCodec codec = new NexusEventCodec();

    @Test
    void testEncodeDecodeRoundTripForAllEvents() {
        Map<String, Object> chartOption = new LinkedHashMap<>();
        chartOption.put("xAxis", Map.of("type", "category", "data", List.of("华东")));
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("region", "华东");
        row.put("total", 120.5);

        List<NexusEventFrame> samples = List.of(
                new NexusEventFrame(NexusEvent.META,
                        new MetaPayload("msg-1", "sess-1", "mock-adapter", "trace-1")),
                new NexusEventFrame(NexusEvent.PROGRESS,
                        new ProgressPayload(List.of(
                                new ProgressStep("step-1", "生成SQL", ProgressStatus.RUNNING, null)))),
                new NexusEventFrame(NexusEvent.TEXT, new TextPayload("你好，世界")),
                new NexusEventFrame(NexusEvent.SQL,
                        new SqlPayload("SELECT region FROM sales", SqlStage.GENERATE, "mysql")),
                new NexusEventFrame(NexusEvent.TABLE,
                        new TablePayload(List.of("region", "total"), List.of(row), 1, false)),
                new NexusEventFrame(NexusEvent.CHART, new ChartPayload("bar", chartOption)),
                new NexusEventFrame(NexusEvent.CITATION,
                        new CitationPayload("doc-1", "制度文档", "chunk-1", "相关片段", 0.91)),
                new NexusEventFrame(NexusEvent.LOG, new LogPayload("节点完成", "耗时 12ms", "retrieve")),
                new NexusEventFrame(NexusEvent.DONE,
                        new DonePayload(1234L, new Usage(10, 20))),
                new NexusEventFrame(NexusEvent.ERROR,
                        new ErrorPayload("PLUGIN_ERROR", "上游失败", "connection reset")));

        for (NexusEventFrame sample : samples) {
            String frame = codec.encode(sample.event(), sample.data());
            assertThat(frame).startsWith("event: " + sample.event().type() + "\ndata: ");
            assertThat(frame).endsWith("\n\n");

            List<NexusEventFrame> decoded = codec.decodeStream(frame);
            assertThat(decoded).hasSize(1);
            assertThat(decoded.get(0).event()).isEqualTo(sample.event());
            assertThat(decoded.get(0).data()).isEqualTo(sample.data());
        }
    }

    @Test
    void testOptionalFieldsAreOmittedFromJson() {
        String frame = codec.encode(NexusEvent.TEXT, new TextPayload("hi"));
        assertThat(frame).isEqualTo("event: text\ndata: {\"delta\":\"hi\"}\n\n");

        String doneFrame = codec.encode(NexusEvent.DONE, new DonePayload(null, null));
        assertThat(doneFrame).isEqualTo("event: done\ndata: {}\n\n");
        List<NexusEventFrame> decoded = codec.decodeStream(doneFrame);
        assertThat(((DonePayload) decoded.get(0).data()).elapsedMs()).isNull();
    }

    @Test
    void testDecodeStreamSkipsHeartbeatCommentsAndSupportsCrlf() {
        String stream = ": ping\n\n"
                + codec.encode(NexusEvent.META, new MetaPayload("m1", "s1", "mock-adapter", "t1"))
                + ": ping\n\n"
                + codec.encode(NexusEvent.TEXT, new TextPayload("hello"))
                + codec.encode(NexusEvent.DONE, new DonePayload(10L, null));
        String crlfStream = stream.replace("\n", "\r\n");

        List<NexusEventFrame> frames = codec.decodeStream(crlfStream);

        assertThat(frames).extracting(NexusEventFrame::event)
                .containsExactly(NexusEvent.META, NexusEvent.TEXT, NexusEvent.DONE);
        codec.validateSequence(frames);
    }

    @Test
    void testValidSequencesPassValidation() {
        List<NexusEventFrame> doneStream = new ArrayList<>();
        doneStream.add(new NexusEventFrame(NexusEvent.META, new MetaPayload("m", "s", "p", "t")));
        doneStream.add(new NexusEventFrame(NexusEvent.TEXT, new TextPayload("ok")));
        doneStream.add(new NexusEventFrame(NexusEvent.DONE, new DonePayload(5L, null)));
        codec.validateSequence(doneStream);

        List<NexusEventFrame> errorStream = List.of(
                new NexusEventFrame(NexusEvent.META, new MetaPayload("m", "s", "p", "t")),
                new NexusEventFrame(NexusEvent.ERROR, new ErrorPayload("PLUGIN_ERROR", "boom", null)));
        codec.validateSequence(errorStream);
    }

    @Test
    void testEmptyStreamIsRejected() {
        assertThatThrownBy(() -> codec.validateSequence(List.of()))
                .isInstanceOf(NexusEventSequenceException.class)
                .hasMessageContaining("empty");
    }

    @Test
    void testStreamNotStartingWithMetaIsRejected() {
        List<NexusEventFrame> frames = List.of(
                new NexusEventFrame(NexusEvent.TEXT, new TextPayload("no meta")),
                new NexusEventFrame(NexusEvent.DONE, new DonePayload(null, null)));
        assertThatThrownBy(() -> codec.validateSequence(frames))
                .isInstanceOf(NexusEventSequenceException.class)
                .hasMessageContaining("first event must be meta");
    }

    @Test
    void testStreamWithoutTerminalEventIsRejected() {
        List<NexusEventFrame> frames = List.of(
                new NexusEventFrame(NexusEvent.META, new MetaPayload("m", "s", "p", "t")),
                new NexusEventFrame(NexusEvent.TEXT, new TextPayload("x")));
        assertThatThrownBy(() -> codec.validateSequence(frames))
                .isInstanceOf(NexusEventSequenceException.class)
                .hasMessageContaining("must end with done or error");
    }

    @Test
    void testEventsAfterTerminalAreRejected() {
        List<NexusEventFrame> frames = List.of(
                new NexusEventFrame(NexusEvent.META, new MetaPayload("m", "s", "p", "t")),
                new NexusEventFrame(NexusEvent.DONE, new DonePayload(null, null)),
                new NexusEventFrame(NexusEvent.TEXT, new TextPayload("after done")));
        assertThatThrownBy(() -> codec.validateSequence(frames))
                .isInstanceOf(NexusEventSequenceException.class)
                .hasMessageContaining("terminal");
    }

    @Test
    void testDuplicateTerminalOrDuplicateMetaIsRejected() {
        List<NexusEventFrame> doubleTerminal = List.of(
                new NexusEventFrame(NexusEvent.META, new MetaPayload("m", "s", "p", "t")),
                new NexusEventFrame(NexusEvent.ERROR, new ErrorPayload("PLUGIN_ERROR", "x", null)),
                new NexusEventFrame(NexusEvent.DONE, new DonePayload(null, null)));
        assertThatThrownBy(() -> codec.validateSequence(doubleTerminal))
                .isInstanceOf(NexusEventSequenceException.class)
                .hasMessageContaining("terminal");

        List<NexusEventFrame> doubleMeta = List.of(
                new NexusEventFrame(NexusEvent.META, new MetaPayload("m", "s", "p", "t")),
                new NexusEventFrame(NexusEvent.META, new MetaPayload("m2", "s", "p", "t")),
                new NexusEventFrame(NexusEvent.DONE, new DonePayload(null, null)));
        assertThatThrownBy(() -> codec.validateSequence(doubleMeta))
                .isInstanceOf(NexusEventSequenceException.class)
                .hasMessageContaining("meta");
    }

    @Test
    void testErrorEventWithUnknownCodeIsRejected() {
        List<NexusEventFrame> frames = List.of(
                new NexusEventFrame(NexusEvent.META, new MetaPayload("m", "s", "p", "t")),
                new NexusEventFrame(NexusEvent.ERROR, new ErrorPayload("NOT_A_CODE", "x", null)));
        assertThatThrownBy(() -> codec.validateSequence(frames))
                .isInstanceOf(NexusEventSequenceException.class)
                .hasMessageContaining("platform error code");
    }

    @Test
    void testDecodeRejectsUnknownEventAndUnknownFields() {
        assertThatThrownBy(() -> codec.decodeStream("event: nope\ndata: {}\n\n"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unknown Nexus event type");

        assertThatThrownBy(() -> codec.decodeStream("event: text\ndata: {\"delta\":\"x\",\"extra\":1}\n\n"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid payload");

        assertThatThrownBy(() -> codec.decodeStream("event: text\n\n"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("missing data");
    }

    @Test
    void testEnumHelpers() {
        assertThat(NexusEvent.fromType("meta")).isEqualTo(NexusEvent.META);
        assertThat(NexusEvent.ERROR.isTerminal()).isTrue();
        assertThat(NexusEvent.DONE.isTerminal()).isTrue();
        assertThat(NexusEvent.TEXT.isTerminal()).isFalse();
        assertThat(ProgressStatus.fromValue("success")).isEqualTo(ProgressStatus.SUCCESS);
        assertThat(SqlStage.fromValue("correct")).isEqualTo(SqlStage.CORRECT);
        assertThat(NexusErrorCode.fromCode("RATE_LIMITED").httpStatus()).isEqualTo(429);
        assertThat(NexusErrorCode.isValidCode("NOPE")).isFalse();
    }
}