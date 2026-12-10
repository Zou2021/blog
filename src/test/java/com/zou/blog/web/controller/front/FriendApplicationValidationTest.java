package com.zou.blog.web.controller.front;

import com.zou.blog.model.domain.Link;
import com.zou.blog.service.FriendApplications;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class FriendApplicationValidationTest {
    @Test
    void invalidFieldsNeverReachTheDatabase() {
        JdbcTemplate db = mock(JdbcTemplate.class);
        FriendApplications service = new FriendApplications(db);
        Link form = new Link();
        form.setLinkName("Hyde Blog");
        form.setLinkDescribe("写点东西");
        form.setLinkUrl("https://site.example/");
        form.setLinkLogo("https://site.example/avatar");
        for (String blank : new String[]{"", "  ", "\t\n", "\u3000\u00a0", "\ufeff"}) {
            for (int field = 0; field < 4; field++) {
                switch (field) {
                    case 0: form.setLinkName(blank); break;
                    case 1: form.setLinkDescribe(blank); break;
                    case 2: form.setLinkUrl(blank); break;
                    default: form.setLinkLogo(blank);
                }
                assertThatThrownBy(() -> service.submit(form)).isInstanceOf(IllegalArgumentException.class);
                form.setLinkName("Hyde Blog"); form.setLinkDescribe("写点东西");
                form.setLinkUrl("https://site.example/"); form.setLinkLogo("https://site.example/avatar");
            }
        }
        for (String bad : new String[]{"example.com","ftp://site.example","https://","https://incomplete",
                "https://bad host.example","https://user@site.example","https://site.example:70000","https://site.example:"}) {
            form.setLinkUrl(bad);
            assertThatThrownBy(() -> service.submit(form)).isInstanceOf(IllegalArgumentException.class);
            form.setLinkUrl("https://site.example"); form.setLinkLogo(bad);
            assertThatThrownBy(() -> service.submit(form)).isInstanceOf(IllegalArgumentException.class);
            form.setLinkLogo("https://site.example/avatar");
        }
        verifyNoInteractions(db);
    }
}
