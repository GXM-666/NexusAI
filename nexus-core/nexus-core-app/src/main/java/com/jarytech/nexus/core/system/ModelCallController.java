package com.jarytech.nexus.core.system;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.jarytech.nexus.iam.support.PrincipalResolver;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 模型调用日志与统计接口（ADMIN）。
 *
 * @author jarytech
 * @version 1.0
 * @since 2026-12-17
 */
@RestController
@RequestMapping("/api/v1/model-calls")
public class ModelCallController {

    private final ModelCallLogMapper mapper;
    private final PrincipalResolver principalResolver;

    public ModelCallController(ModelCallLogMapper mapper, PrincipalResolver principalResolver) {
        this.mapper = mapper;
        this.principalResolver = principalResolver;
    }

    @GetMapping
    public List<ModelCallLog> list(
            @RequestParam(defaultValue = "50") int limit, HttpServletRequest request) {
        principalResolver.requireAdmin(request);
        int safeLimit = Math.min(Math.max(limit, 1), 500);
        return mapper.selectList(new LambdaQueryWrapper<ModelCallLog>()
                .orderByDesc(ModelCallLog::getId).last("LIMIT " + safeLimit));
    }

    @GetMapping("/stats")
    public Map<String, Object> stats(
            @RequestParam(defaultValue = "7") int days, HttpServletRequest request) {
        principalResolver.requireAdmin(request);
        int safeDays = Math.min(Math.max(days, 1), 90);
        LocalDateTime since = LocalDate.now().minusDays(safeDays - 1L).atStartOfDay();
        List<ModelCallLog> logs = mapper.selectList(new LambdaQueryWrapper<ModelCallLog>()
                .ge(ModelCallLog::getCreatedAt, since));
        return buildStats(logs);
    }

    private Map<String, Object> buildStats(List<ModelCallLog> logs) {
        long total = logs.size();
        long success = logs.stream().filter(item -> "SUCCESS".equals(item.getStatus())).count();
        long promptTokens = logs.stream().mapToLong(item -> value(item.getPromptTokens())).sum();
        long completionTokens = logs.stream().mapToLong(item -> value(item.getCompletionTokens())).sum();
        List<Long> latencies = new ArrayList<>();
        for (ModelCallLog item : logs) {
            if (item.getLatencyMs() != null) {
                latencies.add(item.getLatencyMs());
            }
        }
        latencies.sort(Comparator.naturalOrder());
        double avgLatency = latencies.isEmpty() ? 0
                : latencies.stream().mapToLong(Long::longValue).average().orElse(0);
        long p95 = latencies.isEmpty() ? 0
                : latencies.get(Math.min(latencies.size() - 1, (int) Math.ceil(latencies.size() * 0.95) - 1));

        Map<String, List<ModelCallLog>> byModelGroups = new TreeMap<>();
        Map<LocalDate, List<ModelCallLog>> byDayGroups = new TreeMap<>();
        for (ModelCallLog item : logs) {
            byModelGroups.computeIfAbsent(item.getModelName(), key -> new ArrayList<>()).add(item);
            LocalDate day = item.getCreatedAt() == null ? LocalDate.now() : item.getCreatedAt().toLocalDate();
            byDayGroups.computeIfAbsent(day, key -> new ArrayList<>()).add(item);
        }
        List<Map<String, Object>> byModel = new ArrayList<>();
        byModelGroups.forEach((model, items) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("model", model);
            row.put("calls", items.size());
            row.put("successRate", rate(items));
            row.put("avgLatencyMs", averageLatency(items));
            row.put("promptTokens", items.stream().mapToLong(i -> value(i.getPromptTokens())).sum());
            row.put("completionTokens", items.stream().mapToLong(i -> value(i.getCompletionTokens())).sum());
            byModel.add(row);
        });
        byModel.sort((a, b) -> Integer.compare((Integer) b.get("calls"), (Integer) a.get("calls")));

        List<Map<String, Object>> dailyTrend = new ArrayList<>();
        byDayGroups.forEach((day, items) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("date", day.toString());
            row.put("calls", items.size());
            row.put("errors", (int) items.stream().filter(i -> !"SUCCESS".equals(i.getStatus())).count());
            row.put("promptTokens", items.stream().mapToLong(i -> value(i.getPromptTokens())).sum());
            row.put("completionTokens", items.stream().mapToLong(i -> value(i.getCompletionTokens())).sum());
            dailyTrend.add(row);
        });

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("days", null);
        result.put("totalCalls", total);
        result.put("successCount", success);
        result.put("errorCount", total - success);
        result.put("successRate", total == 0 ? 0.0 : round((double) success / total));
        result.put("avgLatencyMs", round(avgLatency));
        result.put("p95LatencyMs", p95);
        result.put("promptTokens", promptTokens);
        result.put("completionTokens", completionTokens);
        result.put("byModel", byModel);
        result.put("dailyTrend", dailyTrend);
        return result;
    }

    private double rate(List<ModelCallLog> items) {
        if (items.isEmpty()) {
            return 0.0;
        }
        long success = items.stream().filter(item -> "SUCCESS".equals(item.getStatus())).count();
        return round((double) success / items.size());
    }

    private double averageLatency(List<ModelCallLog> items) {
        List<Long> values = items.stream().map(ModelCallLog::getLatencyMs)
                .filter(value -> value != null).toList();
        if (values.isEmpty()) {
            return 0.0;
        }
        return round(values.stream().mapToLong(Long::longValue).average().orElse(0));
    }

    private long value(Integer number) {
        return number == null ? 0L : number;
    }

    private double round(double number) {
        return Math.round(number * 10000.0) / 10000.0;
    }
}
