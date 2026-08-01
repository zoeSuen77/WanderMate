package com.wandermate.api.service;

import com.wandermate.api.dto.AssistantDtos.AgentTaskRequest;
import com.wandermate.api.dto.AssistantDtos.AgentTaskResponse;

public interface AgentServiceClient {
    AgentTaskResponse execute(AgentTaskRequest request);
}
