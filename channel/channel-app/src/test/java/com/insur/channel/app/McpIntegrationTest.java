package com.insur.channel.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.insur.channel.mcp.McpGuard;
import com.insur.channel.product.ProductCatalog;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * MCP 서버: 도구 목록, 견적 도구, 긴급 정지, 감사 기록, 운영자 인증. 호출 기록이 커밋되므로 트랜잭션 없이 돌리고 끝에 지운다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(ChannelTestConfig.class)
class McpIntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    FakeCoreApi core;
    @Autowired
    ProductCatalog catalog;
    @Autowired
    McpGuard guard;
    @Autowired
    JdbcTemplate jdbc;

    long lastLogId;

    @BeforeEach
    void setUp() {
        core.reset();
        catalog.evict();
        guard.setSwitch(true, "시험", "test");
        lastLogId = jdbc.queryForObject("SELECT COALESCE(MAX(LOG_ID), 0) FROM TB_MCP_CALL_LOG", Long.class);
    }

    @AfterEach
    void tearDown() {
        guard.setSwitch(true, "시험 끝", "test");
        jdbc.update("DELETE FROM TB_MCP_CALL_LOG WHERE LOG_ID > ?", lastLogId);
    }

    String rpc(String method, String params) throws Exception {
        MvcResult r = mvc.perform(post("/mcp").contentType(MediaType.APPLICATION_JSON).accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                        .content("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"" + method + "\"" + (params == null ? "" : ",\"params\":" + params) + "}"))
                .andReturn();
        if (r.getRequest().isAsyncStarted()) {
            r = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch(r)).andReturn();
        }
        return r.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    }

    @Test
    void 읽기_전용_도구_네개만_연다() throws Exception {
        String res = rpc("tools/list", null);
        List<String> names = JsonPath.read(res, "$.result.tools[*].name");
        assertThat(names).containsExactlyInAnyOrder("list_products", "get_product", "quote_premium", "get_application_link");
        List<Boolean> readOnly = JsonPath.read(res, "$.result.tools[*].annotations.readOnlyHint");
        assertThat(readOnly).containsOnly(true);
    }

    @Test
    void 견적_도구는_나이를_종목에_맞는_칸에_넣고_가입_링크와_안내를_준다() throws Exception {
        String res = rpc("tools/call", """
                {"name":"quote_premium","arguments":{"prdCd":"TRV-T","age":33,"travelRegion":"asia"}}""");
        assertThat((Boolean) JsonPath.read(res, "$.result.isError")).isFalse();
        String text = JsonPath.read(res, "$.result.content[0].text");
        assertThat(text).contains("\"applicationUrl\":\"http://127.0.0.1:5174/apply?prdCd=TRV-T").contains("가입 권유가 아닙니다");
        assertThat(core.quotes).singleElement().satisfies(q -> {
            assertThat(q.rating().insuredAge()).isEqualTo(33);
            assertThat(q.rating().driverAge()).isNull();
            assertThat(q.rating().travelRegion()).isEqualTo("ASIA");
        });
        assertThat(jdbc.queryForList("SELECT TOOL_NM || ':' || RESULT_CD FROM TB_MCP_CALL_LOG WHERE LOG_ID > ?", String.class, lastLogId))
                .containsExactly("quote_premium:OK");
    }

    @Test
    void 없는_상품은_도구_오류로_답하고_기록한다() throws Exception {
        String res = rpc("tools/call", "{\"name\":\"get_product\",\"arguments\":{\"prdCd\":\"NOPE\"}}");
        assertThat((Boolean) JsonPath.read(res, "$.result.isError")).isTrue();
        assertThat(jdbc.queryForObject("SELECT ERROR_CD FROM TB_MCP_CALL_LOG WHERE LOG_ID > ?", String.class, lastLogId)).isEqualTo("E-QTE-001");
    }

    @Test
    void 긴급_정지하면_503_이고_운영자만_바꾼다() throws Exception {
        mvc.perform(post("/admin/mcp/switch").contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false,\"reason\":\"x\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/admin/mcp/switch").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors
                        .httpBasic("channel-admin", "test-admin-pass"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false,\"reason\":\"이상 호출\"}"))
                .andExpect(status().isOk());
        mvc.perform(post("/mcp").contentType(MediaType.APPLICATION_JSON).accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                .content("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\"}")).andExpect(status().isServiceUnavailable());
        mvc.perform(get("/admin/mcp/switch").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors
                .httpBasic("channel-admin", "test-admin-pass"))).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                .jsonPath("$.enabledYn").value(false));
    }
}
