package com.insur.channel.mcp;

import com.insur.channel.mcp.mapper.McpMapper;
import java.security.Principal;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * MCP 운영: 긴급 정지 스위치와 최근 호출 기록. 채널 운영자 계정(HTTP Basic, channel-app 보안 설정)만 쓴다.
 */
@RestController
public class McpAdminController {

    private final McpGuard guard;
    private final McpMapper mapper;

    public McpAdminController(McpGuard guard, McpMapper mapper) {
        this.guard = guard;
        this.mapper = mapper;
    }

    public record SwitchRequest(boolean enabled, String reason) {
    }

    @GetMapping("/admin/mcp/switch")
    public McpMapper.Switch current() {
        return guard.currentSwitch();
    }

    @PostMapping("/admin/mcp/switch")
    public McpMapper.Switch change(Principal principal, @RequestBody SwitchRequest req) {
        if (req.reason() == null || req.reason().isBlank()) {
            throw new com.insur.channel.common.ChannelException("E-MCP-004", "바꾸는 이유를 적어 주세요.");
        }
        return guard.setSwitch(req.enabled(), req.reason().trim(), principal.getName());
    }

    @GetMapping("/admin/mcp/calls")
    public List<McpMapper.CallLog> calls(@RequestParam(defaultValue = "50") int limit) {
        return mapper.recentCallLogs(Math.max(1, Math.min(500, limit)));
    }
}
