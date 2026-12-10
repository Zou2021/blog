package com.total.ai;
/** Server-only original image provider settings, reused by Blog and Chat. */
public class ImageSupplierProperties {
 private boolean enabled=true;
 private String baseUrl="https://zhi-api.com/v1",fallbackBaseUrl="https://zhi-api.com/v1",apiKey="",fallbackApiKey="",model="gpt-image-2.5-sunburst";
 private int connectTimeoutMs=5000,timeoutMs=150000,maxBytes=8388608;
 private String size="1024x1024",quality="medium",outputFormat="jpeg",responseFormat="";
 public boolean isConfigured(){return enabled&&getApiKey()!=null&&!getApiKey().trim().isEmpty();}
 public boolean isEnabled(){return enabled;} public void setEnabled(boolean v){enabled=v;}
 public String getBaseUrl(){return baseUrl==null||baseUrl.trim().isEmpty()?fallbackBaseUrl:baseUrl;} public void setBaseUrl(String v){baseUrl=v;}
 public String getFallbackBaseUrl(){return fallbackBaseUrl;}public void setFallbackBaseUrl(String v){fallbackBaseUrl=v;}
 @com.fasterxml.jackson.annotation.JsonIgnore public String getApiKey(){return apiKey==null||apiKey.trim().isEmpty()?fallbackApiKey:apiKey;}public void setApiKey(String v){apiKey=v;}
 @com.fasterxml.jackson.annotation.JsonIgnore public String getFallbackApiKey(){return fallbackApiKey;}public void setFallbackApiKey(String v){fallbackApiKey=v;}
 public String getModel(){return model;}public void setModel(String v){model=v;}
 public int getConnectTimeoutMs(){return connectTimeoutMs;}public void setConnectTimeoutMs(int v){connectTimeoutMs=v;}
 public int getTimeoutMs(){return timeoutMs;}public void setTimeoutMs(int v){timeoutMs=v;}
 public int getMaxBytes(){return maxBytes;}public void setMaxBytes(int v){maxBytes=v;}
 public String getSize(){return size;}public void setSize(String v){size=v;}
 public String getQuality(){return quality;}public void setQuality(String v){quality=v;}
 public String getOutputFormat(){return outputFormat;}public void setOutputFormat(String v){outputFormat=v;}
 public String getResponseFormat(){return responseFormat;}public void setResponseFormat(String v){responseFormat=v;}
}
