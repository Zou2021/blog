package com.zou.blog.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.mail.MailSenderAutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionEvaluationReport;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MailTimeoutConfigurationTest {
    @Test
    void smtpTimeoutDefaultsBindToActualMailSenderAndRemainOverridable() throws Exception {
        EnumerablePropertySource<?> yaml = (EnumerablePropertySource<?>) new YamlPropertySourceLoader()
                .load("blog", new ClassPathResource("blog.yml")).get(0);
        String[] mailProperties = Arrays.stream(yaml.getPropertyNames())
                .filter(name -> name.startsWith("spring.mail."))
                .map(name -> name + "=" + yaml.getProperty(name))
                .toArray(String[]::new);
        for (String override : new String[]{"", "7000"}) {
            ApplicationContextRunner runner = new ApplicationContextRunner()
                    // Conditions must see host before auto-configuration is registered.
                    .withPropertyValues(mailProperties)
                    .withConfiguration(AutoConfigurations.of(MailSenderAutoConfiguration.class));
            if (!override.isEmpty()) runner = runner.withPropertyValues("BLOG_MAIL_CONNECTION_TIMEOUT_MS=" + override);
            runner.run(context -> {
                assertEquals("smtp.qq.com", context.getEnvironment().getProperty("spring.mail.host"));
                assertTrue(context.getBeanNamesForType(JavaMailSenderImpl.class).length > 0,
                        () -> {
                            StringBuilder report = new StringBuilder();
                            ConditionEvaluationReport.get(context.getBeanFactory()).getConditionAndOutcomesBySource()
                                    .forEach((source, outcomes) -> outcomes.forEach(outcome ->
                                            report.append(source).append(": ").append(outcome.getOutcome()).append('\n')));
                            return report.toString();
                        });
                JavaMailSenderImpl sender = context.getBean(JavaMailSenderImpl.class);
                assertEquals(override.isEmpty() ? "5000" : override,
                        sender.getJavaMailProperties().getProperty("mail.smtp.connectiontimeout"));
                assertEquals("15000", sender.getJavaMailProperties().getProperty("mail.smtp.timeout"));
                assertEquals("15000", sender.getJavaMailProperties().getProperty("mail.smtp.writetimeout"));
            });
        }
    }
}
