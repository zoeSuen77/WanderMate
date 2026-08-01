package com.wandermate.api.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "wandermate.agent")
public class AgentInternalProperties {
    private String internalToken = "";
    private boolean enabled = false;
    private boolean writeEnabled = false;
    private boolean complexPlanningEnabled = false;
    private boolean ragEnabled = false;
    private String baseUrl = "http://127.0.0.1:8090";
    private int requestTimeoutSeconds = 15;

    public String getInternalToken() { return internalToken; }
    public void setInternalToken(String internalToken) { this.internalToken = internalToken; }
    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public boolean isWriteEnabled() { return writeEnabled; }
    public void setWriteEnabled(boolean writeEnabled) { this.writeEnabled = writeEnabled; }
    public boolean isComplexPlanningEnabled() { return complexPlanningEnabled; }
    public void setComplexPlanningEnabled(boolean complexPlanningEnabled) { this.complexPlanningEnabled = complexPlanningEnabled; }
    public boolean isRagEnabled() { return ragEnabled; }
    public void setRagEnabled(boolean ragEnabled) { this.ragEnabled = ragEnabled; }
    public String getBaseUrl() { return baseUrl; }
    public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
    public int getRequestTimeoutSeconds() { return requestTimeoutSeconds; }
    public void setRequestTimeoutSeconds(int requestTimeoutSeconds) { this.requestTimeoutSeconds = requestTimeoutSeconds; }
}
