package com.wandermate.api.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "wandermate.maps")
public class MapProperties {
    private String provider = "amap";
    private final Amap amap = new Amap();

    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }
    public Amap getAmap() { return amap; }

    public static class Amap {
        private String webServiceKey = "";
        private String jsKey = "";
        private String securityCode = "";

        public String getWebServiceKey() { return webServiceKey; }
        public void setWebServiceKey(String webServiceKey) { this.webServiceKey = webServiceKey; }
        public String getJsKey() { return jsKey; }
        public void setJsKey(String jsKey) { this.jsKey = jsKey; }
        public String getSecurityCode() { return securityCode; }
        public void setSecurityCode(String securityCode) { this.securityCode = securityCode; }
    }
}
