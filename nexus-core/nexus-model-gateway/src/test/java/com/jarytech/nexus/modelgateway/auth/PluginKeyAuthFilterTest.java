package com.jarytech.nexus.modelgateway.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jarytech.nexus.modelgateway.config.ModelGatewayProperties;

/**
 * 插件 key 鉴权过滤器测试。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
class PluginKeyAuthFilterTest {

    private PluginKeyAuthFilter filterWithKeys(List<String> keys) {
        ModelGatewayProperties properties = new ModelGatewayProperties();
        properties.setPluginKeys(keys);
        return new PluginKeyAuthFilter(new PluginKeyVerifier(properties), new ObjectMapper());
    }

    @Test
    void testValidBearerKeyPassesThrough() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/llm/v1/chat/completions");
        request.addHeader("Authorization", "Bearer plugin-key-1");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filterWithKeys(List.of("plugin-key-1", "plugin-key-2")).doFilter(request, response, chain);

        assertThat(chain.getRequest()).isNotNull();
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void testMissingAuthorizationHeaderReturns401() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/llm/v1/chat/completions");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filterWithKeys(List.of("plugin-key-1")).doFilter(request, response, chain);

        assertThat(chain.getRequest()).isNull();
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString()).contains("\"code\":\"UNAUTHORIZED\"");
    }

    @Test
    void testWrongKeyReturns401() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/llm/v1/chat/completions");
        request.addHeader("Authorization", "Bearer wrong-key");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filterWithKeys(List.of("plugin-key-1")).doFilter(request, response, chain);

        assertThat(chain.getRequest()).isNull();
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString()).contains("UNAUTHORIZED");
    }

    @Test
    void testNonBearerAuthorizationIsRejected() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/llm/v1/chat/completions");
        request.addHeader("Authorization", "Basic abc");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filterWithKeys(List.of("plugin-key-1")).doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(401);
    }

    @Test
    void testNoConfiguredKeysFailsClosed() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/llm/v1/chat/completions");
        request.addHeader("Authorization", "Bearer anything");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filterWithKeys(List.of()).doFilter(request, response, chain);

        assertThat(chain.getRequest()).isNull();
        assertThat(response.getStatus()).isEqualTo(401);
    }
}