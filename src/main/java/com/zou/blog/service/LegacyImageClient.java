package com.zou.blog.service;
import com.total.ai.ImageSupplierClient;
import com.zou.blog.config.LegacyImageProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import okhttp3.OkHttpClient;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Autowired;
/** Blog adapter for the shared, pinned third-tier image supplier. */
@Component public class LegacyImageClient extends ImageSupplierClient {
 @Autowired public LegacyImageClient(LegacyImageProperties p,ObjectMapper json){super(p,json);}
 LegacyImageClient(LegacyImageProperties p,ObjectMapper json,OkHttpClient http,boolean test){super(p,json,http,test);}
}
