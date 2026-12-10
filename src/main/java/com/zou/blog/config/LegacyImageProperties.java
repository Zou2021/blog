package com.zou.blog.config;
import com.total.ai.ImageSupplierProperties;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
@Component @ConfigurationProperties(prefix="ai.image-fallback")
public class LegacyImageProperties extends ImageSupplierProperties { }
