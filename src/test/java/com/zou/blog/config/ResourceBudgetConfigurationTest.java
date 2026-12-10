package com.zou.blog.config;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ResourceBudgetConfigurationTest {

    @Test
    void allApplicationContextsHaveBoundedAndOverridableResourceBudgets() throws IOException {
        Path root = repositoryRoot();

        assertBudget(root.resolve("blog/src/main/resources/blog.yml"),
                "BLOG", 32, 2, "max-active", 6, "min-idle", 1);
        assertBudget(root.resolve("chat/src/main/resources/chat.yml"),
                "CHAT", 48, 4, "maximum-pool-size", 6, "minimum-idle", 1);
        assertBudget(root.resolve("puke/src/main/resources/puke.yml"),
                "PUKE", 24, 2, "maximum-pool-size", 4, "minimum-idle", 1);
        assertBudget(root.resolve("WeChatSteps/src/main/resources/zepp.yml"),
                "ZEPP", 16, 1, "maximum-pool-size", 4, "minimum-idle", 1);
        assertBudget(root.resolve("zjh/src/main/resources/zjh.yml"),
                "ZJH", 32, 2, "maximum-pool-size", 4, "minimum-idle", 1);
        assertBudget(root.resolve("zjh/src/main/resources/application.yml"),
                "ZJH", 32, 2, "maximum-pool-size", 4, "minimum-idle", 1);
    }

    @Test
    void webFacingContextsEnableProductionCachingAndGracefulShutdown() throws IOException {
        Path root = repositoryRoot();
        List<Path> resources = Arrays.asList(
                root.resolve("blog/src/main/resources/blog.yml"),
                root.resolve("chat/src/main/resources/chat.yml"),
                root.resolve("puke/src/main/resources/puke.yml"),
                root.resolve("WeChatSteps/src/main/resources/zepp.yml"),
                root.resolve("zjh/src/main/resources/zjh.yml"),
                root.resolve("zjh/src/main/resources/application.yml"));

        for (Path resource : resources) {
            String source = readAndValidateYaml(resource);
            assertThat(source).as(resource.toString())
                    .contains("shutdown: graceful")
                    .contains("timeout-per-shutdown-phase:")
                    .contains("cache:")
                    .contains("period: ${");
        }

        assertThat(readAndValidateYaml(root.resolve("blog/src/main/resources/blog.yml")))
                .contains("cache: ${BLOG_THYMELEAF_CACHE:true}");
        assertThat(readAndValidateYaml(root.resolve("chat/src/main/resources/chat.yml")))
                .contains("cache: ${CHAT_THYMELEAF_CACHE:true}")
                .contains("max-connections: ${CHAT_TOMCAT_MAX_CONNECTIONS:512}");
        assertThat(readAndValidateYaml(root.resolve("puke/src/main/resources/puke.yml")))
                .contains("cache: ${PUKE_THYMELEAF_CACHE:true}");
    }

    private static void assertBudget(
            Path resource,
            String prefix,
            int maxThreads,
            int minThreads,
            String maxPoolProperty,
            int maxPool,
            String minPoolProperty,
            int minPool) throws IOException {
        String source = readAndValidateYaml(resource);
        assertThat(source).as(resource.toString())
                .contains("max: ${" + prefix + "_TOMCAT_MAX_THREADS:" + maxThreads + "}")
                .contains("min-spare: ${" + prefix + "_TOMCAT_MIN_SPARE_THREADS:"
                        + minThreads + "}")
                .contains(maxPoolProperty + ": ${" + prefix + "_DB_"
                        + ("BLOG".equals(prefix) ? "MAX_ACTIVE" : "POOL_SIZE")
                        + ":" + maxPool + "}")
                .contains(minPoolProperty + ": ${" + prefix + "_DB_MIN_IDLE:"
                        + minPool + "}");
    }

    private static String readAndValidateYaml(Path resource) throws IOException {
        String source = new String(Files.readAllBytes(resource), StandardCharsets.UTF_8);
        Object parsedYaml = new Yaml().load(source);
        assertThat(parsedYaml).as("valid YAML: " + resource).isNotNull();
        return source;
    }

    private static Path repositoryRoot() {
        Path current = Paths.get("").toAbsolutePath().normalize();
        while (current != null) {
            if (Files.isRegularFile(current.resolve("pom.xml"))
                    && Files.isDirectory(current.resolve("blog"))
                    && Files.isDirectory(current.resolve("launcher"))) {
                return current;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Could not locate total repository root");
    }
}
