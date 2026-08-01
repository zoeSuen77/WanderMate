package com.wandermate.api.service;

import com.wandermate.api.config.AgentInternalProperties;
import com.wandermate.api.dto.AssistantDtos.*;
import com.wandermate.api.support.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class AssistantGatewayService {
    private final AgentInternalProperties properties;
    private final AgentServiceClient client;
    private final TripService trips;

    public AssistantGatewayService(AgentInternalProperties properties, AgentServiceClient client, TripService trips) {
        this.properties = properties;
        this.client = client;
        this.trips = trips;
    }

    public SseEmitter stream(UUID tripId, AssistantQueryRequest request) {
        if (!properties.isEnabled()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AGENT_DISABLED",
                "AI 助手尚未启用；现有手动规划功能不受影响");
        }
        trips.get(tripId);
        AssistantQueryContext context = Optional.ofNullable(request.context())
            .orElse(new AssistantQueryContext(null, null, null, null, null, "TRANSIT"));
        AgentTaskResponse result = client.execute(new AgentTaskRequest(tripId, request.message().trim(), context));

        SseEmitter emitter = new SseEmitter(30_000L);
        try {
            send(emitter, "1", "run.started", eventData("runId", result.runId(), "intent", result.intent()));
            String stage = "EXECUTE_READ_TOOL";
            String label = "执行只读查询";
            if ("KNOWLEDGE".equals(result.intent())) {
                stage = "RETRIEVE_USER_DOCUMENTS";
                label = "检索已导入的旅行资料";
            } else if ("NEEDS_CONFIRMATION".equals(result.status())) {
                stage = "CREATE_PROPOSAL";
                label = "生成待确认提案";
            } else if ("DRAFT_READY".equals(result.status())) {
                stage = "RUN_COMPLEX_GRAPH";
                label = "运行复杂规划工作流";
            }
            send(emitter, "2", "stage.changed", eventData("stage", stage, "label", label));
            int eventId = 3;
            if (result.toolCalls() != null) {
                for (AgentToolTrace tool : result.toolCalls()) {
                    send(emitter, String.valueOf(eventId++), "tool.completed", tool);
                }
            }
            send(emitter, String.valueOf(eventId++), "assistant.delta",
                eventData("runId", result.runId(), "text", result.answer()));
            send(emitter, String.valueOf(eventId), "run.completed", result);
            emitter.complete();
        } catch (IOException ex) {
            emitter.completeWithError(ex);
        }
        return emitter;
    }

    private void send(SseEmitter emitter, String id, String event, Object data) throws IOException {
        emitter.send(SseEmitter.event().id(id).name(event).data(data));
    }

    private Map<String, Object> eventData(Object... values) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (int i = 0; i < values.length; i += 2) {
            if (values[i + 1] != null) result.put(String.valueOf(values[i]), values[i + 1]);
        }
        return result;
    }
}
