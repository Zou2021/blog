package com.zou.blog.ui;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;
import java.util.HashMap;
import java.util.Map;
import static org.assertj.core.api.Assertions.assertThat;

class AdminLoginTemplateTest {
    @Test
    void destinationIsEscapedInAFieldAndLoginUsesVersionedSharedRecoveryScripts() {
        String target = "/admin/comments?keyword=%E6%B5%8B%E8%AF%95&page=2#reply";
        Map<String,Object> model = new HashMap<>(); model.put("adminReturnTo", target);
        Document page = Jsoup.parse(AdminLayoutSnapshots.render("admin/admin_login", model));
        assertThat(page.selectFirst("#adminReturnTo").val()).isEqualTo(target);
        assertThat(page.select("script[src$=admin-session.js],script[src$=admin-login.js]")).hasSize(2);
        assertThat(page.selectFirst("#adminAuthStatus").attr("aria-live")).isEqualTo("polite");
    }
}
