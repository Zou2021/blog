package com.total.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Server-only credentials. No toString, public credential endpoint, or client-controlled origin. */
@ConfigurationProperties(prefix="ai.official")
public class OfficialAiProperties {
    public static final String TEXT_MODEL = "gpt-6.2-astra";
    public static final String TEXT_REASONING_EFFORT = "max";
    public static final int MAX_TEXT_OUTPUT_TOKENS = 128_000;
    public static final int MAX_RESPONSES_REQUEST_BYTES = 512_000_000;

    private boolean enabled=true;
    private boolean fallbackEnabled=true;
    public boolean isFallbackEnabled() { return fallbackEnabled; }
    public void setFallbackEnabled(boolean value) { fallbackEnabled = value; }
    private String apiKey="";
    private String proxyHost="127.0.0.1",proxyToken="";
    private int proxyPort;
    private String baseUrl="https://api.openai.com/v1";
    private String textModel=TEXT_MODEL;
    private String imageModel="gpt-image-2.6-sunburst";
    private int connectTimeoutMs=3000,textTimeoutMs=60000,imageTimeoutMs=600000;
    private int streamTimeoutMs=300000;
    private int cooldownMs=30000,quotaCooldownMs=300000;
    private int maxOutputTokens=MAX_TEXT_OUTPUT_TOKENS,maxRequestBytes=MAX_RESPONSES_REQUEST_BYTES;
    public boolean isConfigured(){return enabled&&apiKey!=null&&!apiKey.trim().isEmpty();}
    public boolean isEnabled(){return enabled;} public void setEnabled(boolean v){enabled=v;}
    @com.fasterxml.jackson.annotation.JsonIgnore
    public String getApiKey(){return apiKey;} public void setApiKey(String v){apiKey=v;}
    public String getProxyHost(){return proxyHost;} public void setProxyHost(String v){proxyHost=v;}
    public int getProxyPort(){return proxyPort;} public void setProxyPort(int v){proxyPort=v;}
    @com.fasterxml.jackson.annotation.JsonIgnore public String getProxyToken(){return proxyToken;} public void setProxyToken(String v){proxyToken=v;}
    public String getBaseUrl(){return baseUrl;} public void setBaseUrl(String v){baseUrl=v;}
    public String getTextModel(){return textModel;} public void setTextModel(String v){textModel=v;}
    public String getImageModel(){return imageModel;} public void setImageModel(String v){imageModel=v;}
    public int getConnectTimeoutMs(){return connectTimeoutMs;} public void setConnectTimeoutMs(int v){connectTimeoutMs=v;}
    public int getTextTimeoutMs(){return textTimeoutMs;} public void setTextTimeoutMs(int v){textTimeoutMs=v;}
    public int getStreamTimeoutMs(){return streamTimeoutMs;} public void setStreamTimeoutMs(int v){streamTimeoutMs=v;}
    public int getImageTimeoutMs(){return imageTimeoutMs;} public void setImageTimeoutMs(int v){imageTimeoutMs=v;}
    public int getCooldownMs(){return cooldownMs;} public void setCooldownMs(int v){cooldownMs=v;}
    public int getQuotaCooldownMs(){return quotaCooldownMs;} public void setQuotaCooldownMs(int v){quotaCooldownMs=v;}
    public int getMaxOutputTokens(){return maxOutputTokens;} public void setMaxOutputTokens(int v){maxOutputTokens=v;}
    public int getMaxRequestBytes(){return maxRequestBytes;} public void setMaxRequestBytes(int v){maxRequestBytes=v;}
}
