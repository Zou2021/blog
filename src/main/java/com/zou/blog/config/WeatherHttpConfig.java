package com.zou.blog.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;

@Configuration
public class WeatherHttpConfig {

    @Bean
    public RestTemplate currentWeatherMetricsRestTemplate(
            @Value("${http.client.connect-timeout-ms:2000}") int connectTimeout,
            @Value("${http.client.read-timeout-ms:5000}") int readTimeout)
            throws GeneralSecurityException, IOException {
        // The deployment JDK predates PacIOOS's public CA. Limit the extra trust to this host.
        KeyStore trust = KeyStore.getInstance(KeyStore.getDefaultType());
        trust.load(null, null);
        try (InputStream cert = new ClassPathResource("weather/ssl-com-tls-ecc-root-ca-2022.pem").getInputStream()) {
            trust.setCertificateEntry("ssl-com-tls-ecc-root-ca-2022",
                    CertificateFactory.getInstance("X.509").generateCertificate(cert));
        }
        TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init(trust);
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(null, factory.getTrustManagers(), null);

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory() {
            @Override
            protected void prepareConnection(HttpURLConnection connection, String method) throws IOException {
                super.prepareConnection(connection, method);
                connection.setInstanceFollowRedirects(false);
                if (connection instanceof HttpsURLConnection
                        && "pae-paha.pacioos.hawaii.edu".equalsIgnoreCase(connection.getURL().getHost())) {
                    ((HttpsURLConnection) connection).setSSLSocketFactory(context.getSocketFactory());
                }
            }
        };
        requestFactory.setConnectTimeout(Math.max(1, connectTimeout));
        requestFactory.setReadTimeout(Math.max(1, readTimeout));
        return new RestTemplate(requestFactory);
    }
}
