package com.jarytech.nexus.core.chat.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jarytech.nexus.audit.service.AuditService;
import com.jarytech.nexus.common.error.NexusErrorCode;
import com.jarytech.nexus.common.event.DonePayload;
import com.jarytech.nexus.common.event.ErrorPayload;
import com.jarytech.nexus.common.event.NexusEvent;
import com.jarytech.nexus.common.event.NexusEventCodec;
import com.jarytech.nexus.common.event.NexusEventFrame;
import com.jarytech.nexus.common.event.SqlPayload;
import com.jarytech.nexus.common.event.TablePayload;
import com.jarytech.nexus.common.event.TextPayload;
import com.jarytech.nexus.core.chat.dto.ChatConversationRequest;
import com.jarytech.nexus.core.chat.dto.ChatStreamRequest;
import com.jarytech.nexus.core.chat.dto.ConversationView;
import com.jarytech.nexus.core.chat.dto.FeedbackRequest;
import com.jarytech.nexus.core.chat.dto.MessageView;
import com.jarytech.nexus.core.chat.entity.Conversation;
import com.jarytech.nexus.core.chat.entity.Message;
import com.jarytech.nexus.core.chat.mapper.ConversationMapper;
import com.jarytech.nexus.core.chat.mapper.MessageMapper;
import com.jarytech.nexus.iam.support.CoreException;
import com.jarytech.nexus.iam.support.NexusPrincipal;
import com.jarytech.nexus.pluginregistry.model.AdapterTarget;
import com.jarytech.nexus.pluginregistry.service.PluginRegistryService;

/**
 * 会话、消息与统一对话流服务。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@Service
public class ChatService {

    private static final Logger LOG = LoggerFactory.getLogger(ChatService.class);

    private static final String ROLE_USER = "user";

    private static final String ROLE_ASSISTANT = "assistant";

    private static final String DEFAULT_TITLE = "新会话";

    private static final int MAX_TITLE_LENGTH = 50;

    private static final int MAX_ERROR_BODY_LENGTH = 500;

    private final ConversationMapper conversationMapper;

    private final MessageMapper messageMapper;

    private final PluginRegistryService registryService;

    private final AuditService auditService;

    private final ObjectMapper objectMapper;

    private final NexusEventCodec eventCodec = new NexusEventCodec();

    private final String pluginKey;

    private final int timeoutSeconds;

    private final HttpClient httpClient;

    /**
     * 构造会话服务。
     *
     * @param conversationMapper 会话 Mapper
     * @param messageMapper 消息 Mapper
     * @param registryService 插件注册中心
     * @param auditService 审计服务
     * @param objectMapper JSON 序列化器
     * @param pluginKey 适配器共享密钥
     * @param timeoutSeconds 上游超时秒数
     */
    public ChatService(
            ConversationMapper conversationMapper, MessageMapper messageMapper,
            PluginRegistryService registryService, AuditService auditService,
            ObjectMapper objectMapper,
            @Value("${nexus.plugin-key:dev-plugin-key}") String pluginKey,
            @Value("${nexus.chat.timeout-seconds:120}") int timeoutSeconds) {
        this.conversationMapper = conversationMapper;
        this.messageMapper = messageMapper;
        this.registryService = registryService;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
        this.pluginKey = pluginKey;
        this.timeoutSeconds = timeoutSeconds;
        this.httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    /**
     * 创建会话。
     *
     * @param principal 当前用户
     * @param request 请求
     * @return 会话视图
     */
    public ConversationView createConversation(NexusPrincipal principal, ChatConversationRequest request) {
        Conversation conversation = new Conversation();
        conversation.setTenantId(principal.tenantId());
        conversation.setUserId(principal.userId());
        conversation.setPluginKey(request == null || isBlank(request.pluginId()) ? null : request.pluginId().trim());
        conversation.setTitle(request == null || isBlank(request.title()) ? DEFAULT_TITLE : request.title().trim());
        LocalDateTime now = LocalDateTime.now();
        conversation.setCreatedAt(now);
        conversation.setUpdatedAt(now);
        conversationMapper.insert(conversation);
        return toConversationView(conversation);
    }

    /**
     * 列出当前用户会话。
     *
     * @param principal 当前用户
     * @param pluginId 插件过滤（可选）
     * @return 会话列表
     */
    public List<ConversationView> listConversations(NexusPrincipal principal, String pluginId) {
        LambdaQueryWrapper<Conversation> wrapper = new LambdaQueryWrapper<Conversation>()
                .eq(Conversation::getTenantId, principal.tenantId())
                .eq(Conversation::getUserId, principal.userId());
        if (pluginId != null && !pluginId.isBlank()) {
            wrapper.eq(Conversation::getPluginKey, pluginId.trim());
        }
        wrapper.orderByDesc(Conversation::getUpdatedAt).orderByDesc(Conversation::getId);
        List<ConversationView> views = new ArrayList<>();
        for (Conversation conversation : conversationMapper.selectList(wrapper)) {
            views.add(toConversationView(conversation));
        }
        return views;
    }

    /**
     * 列出会话消息。
     *
     * @param principal 当前用户
     * @param conversationId 会话 ID
     * @return 消息列表
     */
    public List<MessageView> listMessages(NexusPrincipal principal, long conversationId) {
        requireConversation(principal, conversationId);
        List<Message> messages = messageMapper.selectList(new LambdaQueryWrapper<Message>()
                .eq(Message::getConversationId, conversationId).orderByAsc(Message::getId));
        List<MessageView> views = new ArrayList<>();
        for (Message message : messages) {
            views.add(toMessageView(message));
        }
        return views;
    }

    /**
     * 消息反馈。
     *
     * @param principal 当前用户
     * @param messageId 消息 ID
     * @param request 反馈
     * @param traceId 链路 ID
     * @param ip 来源 IP
     * @return 更新后的消息视图
     */
    public MessageView submitFeedback(
            NexusPrincipal principal, long messageId, FeedbackRequest request, String traceId, String ip) {
        if (request == null || request.feedback() == null
                || !("up".equals(request.feedback()) || "down".equals(request.feedback()))) {
            throw new CoreException(NexusErrorCode.INVALID_ARGUMENT, "feedback must be 'up' or 'down'");
        }
        Message message = messageMapper.selectById(messageId);
        if (message == null) {
            throw new CoreException(NexusErrorCode.INVALID_ARGUMENT, "message not found: " + messageId);
        }
        requireConversation(principal, message.getConversationId());
        message.setFeedback(request.feedback());
        message.setFeedbackComment(request.comment());
        messageMapper.updateById(message);
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("messageId", messageId);
        detail.put("feedback", request.feedback());
        auditService.record(String.valueOf(principal.tenantId()), String.valueOf(principal.userId()),
                "CHAT_FEEDBACK", "message:" + messageId, detail, traceId, ip);
        return toMessageView(message);
    }

    /**
     * 准备流式对话：权限校验、会话/用户消息落库、连接适配器。
     *
     * @param principal 当前用户
     * @param request 请求
     * @param traceId 链路 ID
     * @param ip 来源 IP
     * @return 已连接的流上下文
     */
    public PreparedStream prepareStream(
            NexusPrincipal principal, ChatStreamRequest request, String traceId, String ip) {
        if (request == null || isBlank(request.query()) || isBlank(request.pluginId())) {
            throw new CoreException(NexusErrorCode.INVALID_ARGUMENT, "pluginId and query are required");
        }
        String pluginId = request.pluginId().trim();
        String query = request.query();
        AdapterTarget target;
        try {
            target = registryService.requireChatTarget(pluginId, principal);
        } catch (CoreException ex) {
            auditChatFailure(principal, pluginId, request.conversationId(), traceId, ip, ex.getErrorCode(),
                    query, ex.getMessage());
            throw ex;
        }
        long conversationId = resolveConversation(principal, request.conversationId(), pluginId, query);
        long userMessageId = saveUserMessage(conversationId, query);

        ObjectNode body = objectMapper.createObjectNode();
        body.put("query", query);
        body.put("sessionId", String.valueOf(conversationId));
        body.put("conversationId", String.valueOf(conversationId));
        body.set("options", objectMapper.valueToTree(request.options() == null ? Map.of() : request.options()));

        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(target.baseUrl() + target.askPath()))
                .timeout(Duration.ofSeconds(timeoutSeconds))
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .header(HttpHeaders.ACCEPT, MediaType.TEXT_EVENT_STREAM_VALUE)
                .header("X-Nexus-Tenant-Id", String.valueOf(principal.tenantId()))
                .header("X-Nexus-User-Id", String.valueOf(principal.userId()))
                .header("X-Nexus-Trace-Id", traceId)
                .header("X-Nexus-Session-Id", String.valueOf(conversationId))
                .header("X-Nexus-Plugin-Key", pluginKey);
        if (!isBlank(principal.username())) {
            builder.header("X-Nexus-User-Name", principal.username());
        }
        try {
            byte[] payload = objectMapper.writeValueAsBytes(body);
            HttpRequest httpRequest = builder.POST(HttpRequest.BodyPublishers.ofByteArray(payload)).build();
            HttpResponse<InputStream> upstream = httpClient.send(httpRequest,
                    HttpResponse.BodyHandlers.ofInputStream());
            if (upstream.statusCode() < 200 || upstream.statusCode() >= 300) {
                String errorBody;
                try (InputStream stream = upstream.body()) {
                    errorBody = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
                }
                NexusErrorCode code = mapUpstreamStatus(upstream.statusCode());
                String message = "plugin adapter returned HTTP " + upstream.statusCode();
                auditChatFailure(principal, pluginId, conversationId, traceId, ip, code, query, message);
                throw new CoreException(code, message, truncate(errorBody, MAX_ERROR_BODY_LENGTH));
            }
            return new PreparedStream(principal, pluginId, conversationId, userMessageId, traceId, ip,
                    query, upstream, System.nanoTime());
        } catch (HttpTimeoutException ex) {
            auditChatFailure(principal, pluginId, conversationId, traceId, ip, NexusErrorCode.PLUGIN_TIMEOUT,
                    query, ex.getMessage());
            throw new CoreException(NexusErrorCode.PLUGIN_TIMEOUT, "plugin request timed out");
        } catch (IOException ex) {
            auditChatFailure(principal, pluginId, conversationId, traceId, ip, NexusErrorCode.PLUGIN_UNAVAILABLE,
                    query, ex.getMessage());
            throw new CoreException(NexusErrorCode.PLUGIN_UNAVAILABLE,
                    "plugin adapter unavailable", ex.getMessage());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            auditChatFailure(principal, pluginId, conversationId, traceId, ip, NexusErrorCode.PLUGIN_UNAVAILABLE,
                    query, "interrupted");
            throw new CoreException(NexusErrorCode.PLUGIN_UNAVAILABLE, "plugin request interrupted");
        }
    }

    /**
     * 透传适配器 SSE 流并落库最终消息与审计。
     *
     * @param prepared 流上下文
     * @param outputStream 客户端响应输出流
     */
    public void relayStream(PreparedStream prepared, OutputStream outputStream) {
        StreamAccumulator accumulator = new StreamAccumulator();
        SseBlockCollector collector = new SseBlockCollector();
        Consumer<String> blockConsumer = block -> {
            try {
                NexusEventFrame frame = eventCodec.decodeFrame(block);
                if (frame != null) {
                    accumulator.accept(frame);
                }
            } catch (Exception ex) {
                LOG.debug("Ignore undecodable SSE block traceId={}: {}", prepared.traceId(), ex.getMessage());
            }
        };
        boolean clientClosed = false;
        try (InputStream inputStream = prepared.upstream().body()) {
            byte[] buffer = new byte[4096];
            int read;
            while ((read = inputStream.read(buffer)) != -1) {
                collector.feed(buffer, 0, read, blockConsumer);
                try {
                    outputStream.write(buffer, 0, read);
                    outputStream.flush();
                } catch (IOException writeEx) {
                    clientClosed = true;
                    accumulator.appendSyntheticError("PLUGIN_ERROR", "client disconnected", null);
                    break;
                }
            }
            if (!clientClosed) {
                collector.finish(blockConsumer);
            }
        } catch (IOException ex) {
            LOG.warn("Adapter stream interrupted traceId={} conversationId={}: {}",
                    prepared.traceId(), prepared.conversationId(), ex.getMessage());
            if (!accumulator.terminal) {
                accumulator.appendSyntheticError("PLUGIN_ERROR", "plugin stream interrupted", ex.getMessage());
                writeErrorFrame(outputStream, "plugin stream interrupted", ex.getMessage());
            }
        }
        if (!clientClosed && !accumulator.terminal) {
            accumulator.appendSyntheticError("PLUGIN_ERROR", "adapter stream ended unexpectedly", null);
            writeErrorFrame(outputStream, "adapter stream ended unexpectedly", null);
        }
        persistAssistantMessage(prepared, accumulator);
    }

    private void persistAssistantMessage(PreparedStream prepared, StreamAccumulator accumulator) {
        long elapsedMs = accumulator.elapsedMs != null
                ? accumulator.elapsedMs
                : (System.nanoTime() - prepared.startNanos()) / 1_000_000L;
        LocalDateTime now = LocalDateTime.now();
        Message assistant = new Message();
        assistant.setConversationId(prepared.conversationId());
        assistant.setRole(ROLE_ASSISTANT);
        assistant.setContent(accumulator.answer.toString());
        assistant.setEventsJson(writeJsonQuietly(accumulator.events));
        assistant.setSqlText(accumulator.sqlText);
        assistant.setResultSummary(accumulator.resultSummary == null ? null
                : writeJsonQuietly(accumulator.resultSummary));
        assistant.setElapsedMs(elapsedMs);
        assistant.setTraceId(prepared.traceId());
        assistant.setCreatedAt(now);
        try {
            messageMapper.insert(assistant);
        } catch (Exception ex) {
            LOG.error("Failed to persist assistant message conversationId={}", prepared.conversationId(), ex);
        }
        try {
            Conversation update = new Conversation();
            update.setId(prepared.conversationId());
            update.setUpdatedAt(now);
            conversationMapper.updateById(update);
        } catch (Exception ex) {
            LOG.warn("Failed to update conversation timestamp id={}: {}", prepared.conversationId(), ex.getMessage());
        }

        boolean success = accumulator.errorCode == null;
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("conversationId", prepared.conversationId());
        detail.put("pluginId", prepared.pluginId());
        detail.put("userMessageId", prepared.userMessageId());
        detail.put("assistantMessageId", assistant.getId());
        detail.put("status", success ? "SUCCESS" : "ERROR");
        detail.put("errorCode", accumulator.errorCode);
        detail.put("elapsedMs", elapsedMs);
        detail.put("hasSql", accumulator.sqlText != null);
        detail.put("query", truncate(prepared.query(), 200));
        auditService.record(String.valueOf(prepared.principal().tenantId()),
                String.valueOf(prepared.principal().userId()),
                "CHAT_ASK", "plugin:" + prepared.pluginId(), detail, prepared.traceId(), prepared.ip());
    }

    private void auditChatFailure(
            NexusPrincipal principal, String pluginId, Long conversationId, String traceId, String ip,
            NexusErrorCode code, String query, String message) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("conversationId", conversationId);
        detail.put("pluginId", pluginId);
        detail.put("status", "ERROR");
        detail.put("errorCode", code.code());
        detail.put("message", truncate(message, 300));
        detail.put("query", truncate(query, 200));
        auditService.record(String.valueOf(principal.tenantId()), String.valueOf(principal.userId()),
                "CHAT_ASK", "plugin:" + pluginId, detail, traceId, ip);
    }

    private long resolveConversation(NexusPrincipal principal, Long conversationId, String pluginId, String query) {
        if (conversationId == null) {
            Conversation conversation = new Conversation();
            conversation.setTenantId(principal.tenantId());
            conversation.setUserId(principal.userId());
            conversation.setPluginKey(pluginId);
            conversation.setTitle(titleFromQuery(query));
            LocalDateTime now = LocalDateTime.now();
            conversation.setCreatedAt(now);
            conversation.setUpdatedAt(now);
            conversationMapper.insert(conversation);
            return conversation.getId();
        }
        Conversation conversation = requireConversation(principal, conversationId);
        boolean dirty = false;
        if (isBlank(conversation.getTitle()) || DEFAULT_TITLE.equals(conversation.getTitle())) {
            conversation.setTitle(titleFromQuery(query));
            dirty = true;
        }
        if (!pluginId.equals(conversation.getPluginKey())) {
            conversation.setPluginKey(pluginId);
            dirty = true;
        }
        if (dirty) {
            conversation.setUpdatedAt(LocalDateTime.now());
            conversationMapper.updateById(conversation);
        }
        return conversation.getId();
    }

    private long saveUserMessage(long conversationId, String query) {
        Message message = new Message();
        message.setConversationId(conversationId);
        message.setRole(ROLE_USER);
        message.setContent(query);
        message.setCreatedAt(LocalDateTime.now());
        messageMapper.insert(message);
        return message.getId();
    }

    private Conversation requireConversation(NexusPrincipal principal, long conversationId) {
        Conversation conversation = conversationMapper.selectById(conversationId);
        if (conversation == null || conversation.getTenantId() != principal.tenantId()
                || conversation.getUserId() != principal.userId()) {
            throw new CoreException(NexusErrorCode.FORBIDDEN, "conversation not accessible: " + conversationId);
        }
        return conversation;
    }

    private void writeErrorFrame(OutputStream outputStream, String message, String detail) {
        try {
            String frame = eventCodec.encode(NexusEvent.ERROR,
                    new ErrorPayload("PLUGIN_ERROR", message, detail));
            outputStream.write(frame.getBytes(StandardCharsets.UTF_8));
            outputStream.flush();
        } catch (IOException ignored) {
            LOG.debug("Unable to write stream error frame");
        }
    }

    private NexusErrorCode mapUpstreamStatus(int statusCode) {
        return switch (statusCode) {
            case 400 -> NexusErrorCode.INVALID_ARGUMENT;
            case 401, 403, 503 -> NexusErrorCode.PLUGIN_UNAVAILABLE;
            case 504 -> NexusErrorCode.PLUGIN_TIMEOUT;
            default -> NexusErrorCode.PLUGIN_ERROR;
        };
    }

    private ConversationView toConversationView(Conversation conversation) {
        return new ConversationView(conversation.getId(), conversation.getPluginKey(), conversation.getTitle(),
                conversation.getCreatedAt(), conversation.getUpdatedAt());
    }

    private MessageView toMessageView(Message message) {
        return new MessageView(message.getId(), message.getRole(), message.getContent(),
                parseJson(message.getEventsJson()), parseJson(message.getResultSummary()),
                message.getSqlText(), message.getElapsedMs(), message.getTraceId(),
                message.getFeedback(), message.getCreatedAt());
    }

    private Object parseJson(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            JsonNode node = objectMapper.readTree(json);
            return node;
        } catch (Exception ex) {
            return json;
        }
    }

    private String writeJsonQuietly(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            LOG.warn("JSON serialization failed: {}", ex.getMessage());
            return null;
        }
    }

    private String titleFromQuery(String query) {
        String trimmed = query == null ? DEFAULT_TITLE : query.trim();
        if (trimmed.isEmpty()) {
            return DEFAULT_TITLE;
        }
        return trimmed.length() > MAX_TITLE_LENGTH ? trimmed.substring(0, MAX_TITLE_LENGTH) : trimmed;
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() > maxLength ? value.substring(0, maxLength) : value;
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /**
     * 已连接的流上下文。
     *
     * @param principal 当前用户
     * @param pluginId 插件 ID
     * @param conversationId 会话 ID
     * @param userMessageId 用户消息 ID
     * @param traceId 链路 ID
     * @param ip 来源 IP
     * @param query 用户问题
     * @param upstream 适配器响应流
     * @param startNanos 开始时间（纳秒）
     */
    public record PreparedStream(
            NexusPrincipal principal,
            String pluginId,
            long conversationId,
            long userMessageId,
            String traceId,
            String ip,
            String query,
            HttpResponse<InputStream> upstream,
            long startNanos) {
    }

    private static final class StreamAccumulator {

        private final List<Map<String, Object>> events = new ArrayList<>();

        private final StringBuilder answer = new StringBuilder();

        private String sqlText;

        private Map<String, Object> resultSummary;

        private String errorCode;

        private String errorMessage;

        private Long elapsedMs;

        private boolean terminal;

        void accept(NexusEventFrame frame) {
            Map<String, Object> event = new LinkedHashMap<>();
            event.put("event", frame.event().type());
            event.put("data", frame.data());
            events.add(event);
            switch (frame.event()) {
                case TEXT -> answer.append(((TextPayload) frame.data()).delta());
                case SQL -> sqlText = ((SqlPayload) frame.data()).sql();
                case TABLE -> {
                    TablePayload table = (TablePayload) frame.data();
                    Map<String, Object> summary = new LinkedHashMap<>();
                    summary.put("columns", table.columns());
                    summary.put("rowCount", table.rows().size());
                    summary.put("total", table.total());
                    summary.put("truncated", table.truncated());
                    resultSummary = summary;
                }
                case DONE -> {
                    terminal = true;
                    elapsedMs = ((DonePayload) frame.data()).elapsedMs();
                }
                case ERROR -> {
                    terminal = true;
                    errorCode = ((ErrorPayload) frame.data()).code();
                    errorMessage = ((ErrorPayload) frame.data()).message();
                }
                default -> {
                    // 其他事件仅记录到事件流
                }
            }
        }

        void appendSyntheticError(String code, String message, String detail) {
            ErrorPayload payload = new ErrorPayload(code, message, detail);
            Map<String, Object> event = new LinkedHashMap<>();
            event.put("event", NexusEvent.ERROR.type());
            event.put("data", payload);
            events.add(event);
            if (errorCode == null) {
                errorCode = code;
                errorMessage = message;
            }
            terminal = true;
        }
    }

    private static final class SseBlockCollector {

        private final ByteArrayOutputStream blockBuffer = new ByteArrayOutputStream();

        private final ByteArrayOutputStream lineBuffer = new ByteArrayOutputStream();

        void feed(byte[] bytes, int offset, int length, Consumer<String> blockConsumer) {
            for (int index = offset; index < offset + length; index++) {
                byte current = bytes[index];
                blockBuffer.write(current);
                if (current == '\n') {
                    String line = lineBuffer.toString(StandardCharsets.UTF_8);
                    lineBuffer.reset();
                    if (line.endsWith("\r")) {
                        line = line.substring(0, line.length() - 1);
                    }
                    if (line.isEmpty()) {
                        consumeBlock(blockConsumer);
                    }
                } else {
                    lineBuffer.write(current);
                }
            }
        }

        void finish(Consumer<String> blockConsumer) {
            if (lineBuffer.size() > 0) {
                lineBuffer.reset();
            }
            if (blockBuffer.size() > 0) {
                consumeBlock(blockConsumer);
            }
        }

        private void consumeBlock(Consumer<String> blockConsumer) {
            String block = blockBuffer.toString(StandardCharsets.UTF_8);
            blockBuffer.reset();
            if (!block.isBlank()) {
                blockConsumer.accept(block);
            }
        }
    }
}