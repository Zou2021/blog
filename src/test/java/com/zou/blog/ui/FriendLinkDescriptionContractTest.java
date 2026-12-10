package com.zou.blog.ui;

import org.junit.jupiter.api.Test;
import java.io.IOException;
import static org.assertj.core.api.Assertions.assertThat;

class FriendLinkDescriptionContractTest {
    @Test
    void allThemesShowCompleteDescriptionsInTheDedicatedDirectory() throws IOException {
        for (String theme : new String[]{"firefly","journal","paper","pinghsu","pictorial","bento","galaxy"}) {
            assertThat(TemplateResources.read("templates/themes/"+theme+"/friends.html"))
                    .contains("th:text=\"${site.linkDescribe}\"", "先友后链", "头像链接");
            assertThat(TemplateResources.read("templates/themes/"+theme+"/links.html")).doesNotContain("朋友们", "about-friend-list");
        }
    }
}
