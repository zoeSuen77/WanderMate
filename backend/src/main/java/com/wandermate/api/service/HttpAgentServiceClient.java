package com.wandermate.api.service;

import com.wandermate.api.config.AgentInternalProperties;
import com.wandermate.api.dto.AssistantDtos.AgentTaskRequest;
import com.wandermate.api.dto.AssistantDtos.AgentTaskResponse;
import com.wandermate.api.support.ApiException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

@Component
public class HttpAgentServiceClient implements AgentServiceClient {
    private final AgentInternalProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    @Autowired
    public HttpAgentServiceClient(AgentInternalProperties properties, ObjectMapper objectMapper) {
        this(properties, objectMapper, HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(properties.getRequestTimeoutSeconds()))
            .build());
    }

    HttpAgentServiceClient(AgentInternalProperties properties, ObjectMapper objectMapper, HttpClient httpClient) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = httpClient;
    }

    @Override
    public AgentTaskResponse execute(AgentTaskRequest request) {
        try {
            String base = properties.getBaseUrl().replaceAll("/+$", "");
            HttpRequest httpRequest = HttpRequest.newBuilder(URI.create(base + "/v1/tasks"))
                .timeout(Duration.ofSeconds(properties.getRequestTimeoutSeconds()))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(request)))
                .build();
            HttpResponse<String> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "AGENT_UPSTREAM_ERROR",
                    "Agent Service 返回异常状态 " + response.statusCode());
            }
            return objectMapper.readValue(response.body(), AgentTaskResponse.class);
        } catch (ApiException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AGENT_INTERRUPTED", "Agent 查询已中断");
        } catch (Exception ex) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AGENT_UNAVAILABLE", "Agent Service 暂时无法连接");
        }
    }
}
