package com.zou.blog.ui;

import org.junit.jupiter.api.Test;
import java.io.IOException;
import static org.assertj.core.api.Assertions.assertThat;

class HomePostSummaryContractTest {
    @Test
    void editorialListKeepsTitlesAndSummariesReadableWithoutFixedCardHeights() throws IOException {
        String css = TemplateResources.read("static/css/home.css");
        String home = TemplateResources.read("templates/themes/pinghsu/index.html");
        assertThat(home).contains("home-post-index", "home-post-title", "home-post-summary", "home-post-meta");
        assertThat(css).contains("-webkit-line-clamp: 2", "max-height: 3.6em", "white-space: normal", "minmax(0,1fr)")
                .doesNotContain("max-height: 220px", "height: 136px", "white-space: nowrap !important");
    }
}
