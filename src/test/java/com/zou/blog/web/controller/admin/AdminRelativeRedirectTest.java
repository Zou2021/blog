package com.zou.blog.web.controller.admin;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.boot.autoconfigure.web.ServerProperties;
import org.springframework.boot.autoconfigure.web.embedded.TomcatWebServerFactoryCustomizer;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServer;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.nio.file.Path;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import java.util.regex.Matcher;
import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;

/** Exercise actual Tomcat redirect encoding behind a TLS terminator, not MockHttpServletResponse. */
class AdminRelativeRedirectTest {
    @TempDir Path directory;

    @Test
    void realContainerUsesTheConfiguredRelativeRedirectInsteadOfDowngradingHttps() throws Exception {
        String nginx = new String(Files.readAllBytes(Paths.get("../zjh/deploy/nginx.conf")), StandardCharsets.UTF_8);
        Matcher upstream = Pattern.compile("location / \\{\\s*proxy_pass http://127\\.0\\.0\\.1:8091;([^}]+)\\}").matcher(nginx);
        assertThat(upstream.find()).isTrue();
        assertThat(upstream.group(1)).contains("proxy_http_version 1.1;");
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("blog.yml"));
        String property = yaml.getObject().getProperty("server.tomcat.use-relative-redirects");
        ServerProperties properties = new Binder(new MapConfigurationPropertySource(Collections.singletonMap(
                "server.tomcat.use-relative-redirects", property))).bind("server", Bindable.of(ServerProperties.class)).get();
        TomcatServletWebServerFactory factory = new TomcatServletWebServerFactory(0);
        factory.setAddress(InetAddress.getByName("127.0.0.1"));
        factory.setBaseDirectory(directory.toFile());
        new TomcatWebServerFactoryCustomizer(new StandardEnvironment(), properties).customize(factory);
        WebServer server = factory.getWebServer(context -> context.addServlet("redirect", new HttpServlet() {
            @Override protected void doGet(HttpServletRequest request, HttpServletResponse response) throws java.io.IOException {
                response.sendRedirect("/admin/login?returnTo=%2Fadmin%2Fcomments");
            }
        }).addMapping("/admin/comments"));
        try {
            server.start();
            HttpURLConnection connection = (HttpURLConnection) new URL("http://127.0.0.1:" + server.getPort() + "/admin/comments").openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("X-Forwarded-Proto", "https");
            assertThat(connection.getResponseCode()).isEqualTo(302);
            assertThat(connection.getHeaderField("Location")).isEqualTo("/admin/login?returnTo=%2Fadmin%2Fcomments");
            connection.disconnect();
        } finally { server.stop(); }
    }
}
