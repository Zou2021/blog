package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

class FireflyGuestbookLayoutContractTest {

    @Test
    void friendsDirectoryLivesOutsideTheGuestbook() throws IOException {
        assertThat(TemplateResources.read("templates/themes/firefly/links.html"))
                .doesNotContain("ffSideFriends", "components/guestbook :: friendLinks");
        assertThat(TemplateResources.read("templates/themes/firefly/header.html")).doesNotContain("ffSideFriends");
        assertThat(TemplateResources.read("templates/themes/firefly/friends.html")).contains("申请友链", "本站友链信息");
    }

    @Test
    void videoEntrancesAndSiteInfoAreGone() throws IOException {
        String links = TemplateResources.read("templates/themes/firefly/links.html");
        assertThat(links).doesNotContain("th:replace=\"~{components/guestbook :: videoCard}\"", "th:replace=\"~{components/guestbook :: personalLinks}\"",
                "th:replace=\"~{components/guestbook :: siteInfo}\"", "th:replace=\"~{components/guestbook :: guestbookScripts}\"", "class=\"ff-duo\"");
        // 视频卡的脚本（guestbook-video.js）不再引入，弹幕墙的（guestbook-danmaku.js）照旧；TemplateResources 会把抽取的脚本按原位内联
        assertThat(links).contains("function parseMessageHtml(html)").doesNotContain("getElementById('guestbook-video-buffer')");
        assertThat(TemplateResources.read("static/css/themes/firefly/theme.css"))
                .doesNotContain(".ff-duo", ".ff-entrances", ".ff-siteinfo", ".guestbook-video-card", ".personal-links", ".site-info");
    }
}
