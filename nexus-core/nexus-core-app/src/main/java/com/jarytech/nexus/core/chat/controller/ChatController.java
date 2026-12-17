package com.jarytech.nexus.core.chat.controller;

import java.util.List;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import com.jarytech.nexus.core.chat.dto.ChatConversationRequest;
import com.jarytech.nexus.core.chat.dto.ChatStreamRequest;
import com.jarytech.nexus.core.chat.dto.ConversationView;
import com.jarytech.nexus.core.chat.dto.FeedbackRequest;
import com.jarytech.nexus.core.chat.dto.MessageView;
import com.jarytech.nexus.core.chat.service.ChatService;
import com.jarytech.nexus.iam.support.NexusPrincipal;
import com.jarytech.nexus.iam.support.PrincipalResolver;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 统一对话与会话历史接口。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@RestController
@RequestMapping("/api/v1/chat")
public class ChatController {

    private final ChatService chatService;

    private final PrincipalResolver principalResolver;

    /**
     * 构造对话控制器。
     *
     * @param chatService 会话服务
     * @param principalResolver 主体解析器
     */
    public ChatController(ChatService chatService, PrincipalResolver principalResolver) {
        this.chatService = chatService;
        this.principalResolver = principalResolver;
    }

    /**
     * 创建会话。
     *
     * @param body 请求
     * @param request HTTP 请求
     * @return 会话视图
     */
    @PostMapping("/conversations")
    public ConversationView createConversation(
            @RequestBody(required = false) ChatConversationRequest body, HttpServletRequest request) {
        NexusPrincipal principal = principalResolver.require(request);
        return chatService.createConversation(principal, body);
    }

    /**
     * 会话列表。
     *
     * @param pluginId 插件过滤（可选）
     * @param request HTTP 请求
     * @return 会话列表
     */
    @GetMapping("/conversations")
    public List<ConversationView> listConversations(
            @RequestParam(required = false) String pluginId, HttpServletRequest request) {
        NexusPrincipal principal = principalResolver.require(request);
        return chatService.listConversations(principal, pluginId);
    }

    /**
     * 会话消息列表。
     *
     * @param id 会话 ID
     * @param request HTTP 请求
     * @return 消息列表
     */
    @GetMapping("/conversations/{id}/messages")
    public List<MessageView> listMessages(@PathVariable long id, HttpServletRequest request) {
        NexusPrincipal principal = principalResolver.require(request);
        return chatService.listMessages(principal, id);
    }

    /**
     * 统一对话流（SSE 统一事件协议）。
     *
     * @param body 请求
     * @param request HTTP 请求
     * @param response Servlet 响应
     * @return SSE 流
     */
    @PostMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<StreamingResponseBody> stream(
            @RequestBody ChatStreamRequest body, HttpServletRequest request, HttpServletResponse response) {
        NexusPrincipal principal = principalResolver.require(request);
        String traceId = principalResolver.traceId(request);
        ChatService.PreparedStream prepared = chatService.prepareStream(principal, body, traceId,
                principalResolver.clientIp(request));
        response.setHeader("X-Accel-Buffering", "no");
        StreamingResponseBody streamBody = outputStream -> chatService.relayStream(prepared, outputStream);
        return ResponseEntity.ok()
                .contentType(MediaType.TEXT_EVENT_STREAM)
                .cacheControl(CacheControl.noCache())
                .body(streamBody);
    }

    /**
     * 消息反馈。
     *
     * @param id 消息 ID
     * @param body 反馈请求
     * @param request HTTP 请求
     * @return 更新后的消息视图
     */
    @PostMapping("/messages/{id}/feedback")
    public MessageView feedback(@PathVariable long id, @RequestBody FeedbackRequest body,
            HttpServletRequest request) {
        NexusPrincipal principal = principalResolver.require(request);
        return chatService.submitFeedback(principal, id, body, principalResolver.traceId(request),
                principalResolver.clientIp(request));
    }
}