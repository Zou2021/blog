package com.zou.blog.util;

import com.zou.blog.model.dto.MaydayConst;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import javax.servlet.http.Cookie;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class BlogThemeTest {

    /** MaydayConst.OPTIONS 是不可变快照，测试期间换成可写副本，结束后放回原引用。 */
    private Map<String, String> savedOptions;

    @BeforeEach
    void useMutableOptions() {
        savedOptions = MaydayConst.OPTIONS;
        MaydayConst.OPTIONS = new HashMap<>(savedOptions);
        MaydayConst.OPTIONS.remove(BlogTheme.OPTION_KEY);
    }

    @AfterEach
    void restoreOptions() {
        MaydayConst.OPTIONS = savedOptions;
    }

    @Test
    void sevenThemesWithChineseNames() {
        assertThat(BlogTheme.ids()).containsExactly("pinghsu", "paper", "pictorial", "bento", "galaxy", "firefly", "journal");
        assertThat(BlogTheme.isValid("paper")).isTrue();
        assertThat(BlogTheme.isValid("PAPER")).isFalse();
        assertThat(BlogTheme.isValid(null)).isFalse();
        assertThat(BlogTheme.displayName("pinghsu")).isEqualTo("云笺");
        assertThat(BlogTheme.displayName("paper")).isEqualTo("纸墨");
        assertThat(BlogTheme.displayName("pictorial")).isEqualTo("画报");
        assertThat(BlogTheme.displayName("bento")).isEqualTo("格致");
        assertThat(BlogTheme.displayName("galaxy")).isEqualTo("星河");
        assertThat(BlogTheme.displayName("firefly")).isEqualTo("流萤");
        assertThat(BlogTheme.isValid("journal")).isTrue();
        assertThat(BlogTheme.displayName("journal")).isEqualTo("青简");
    }

    @Test
    void configuredFallsBackToPinghsuForMissingOrUnknownValue() {
        assertThat(BlogTheme.configured()).isEqualTo("pinghsu");
        MaydayConst.OPTIONS.put(BlogTheme.OPTION_KEY, "bogus");
        assertThat(BlogTheme.configured()).isEqualTo("pinghsu");
        MaydayConst.OPTIONS.put(BlogTheme.OPTION_KEY, "pictorial");
        assertThat(BlogTheme.configured()).isEqualTo("pictorial");
    }

    @Test
    void previewParameterWinsAndIsRememberedInSessionCookie() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter(BlogTheme.PREVIEW_PARAM, "paper");
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(BlogTheme.resolve(request, response)).isEqualTo("paper");
        Cookie cookie = response.getCookie(BlogTheme.PREVIEW_COOKIE);
        assertThat(cookie).isNotNull();
        assertThat(cookie.getValue()).isEqualTo("paper");
        assertThat(cookie.getMaxAge()).as("会话 Cookie").isEqualTo(-1);
        assertThat(cookie.isHttpOnly()).isTrue();
        assertThat(cookie.getPath()).isEqualTo("/");
    }

    @Test
    void previewCookieAppliesUntilSwitchedOff() {
        MaydayConst.OPTIONS.put(BlogTheme.OPTION_KEY, "paper");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie(BlogTheme.PREVIEW_COOKIE, "pictorial"));
        assertThat(BlogTheme.resolve(request, new MockHttpServletResponse())).isEqualTo("pictorial");

        MockHttpServletRequest off = new MockHttpServletRequest();
        off.setCookies(new Cookie(BlogTheme.PREVIEW_COOKIE, "pictorial"));
        off.setParameter(BlogTheme.PREVIEW_PARAM, BlogTheme.PREVIEW_OFF);
        MockHttpServletResponse response = new MockHttpServletResponse();
        assertThat(BlogTheme.resolve(off, response)).isEqualTo("paper");
        Cookie cleared = response.getCookie(BlogTheme.PREVIEW_COOKIE);
        assertThat(cleared).isNotNull();
        assertThat(cleared.getMaxAge()).isZero();
    }

    @Test
    void unknownPreviewValuesAreIgnored() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter(BlogTheme.PREVIEW_PARAM, "../../etc");
        request.setCookies(new Cookie(BlogTheme.PREVIEW_COOKIE, "nope"));
        MockHttpServletResponse response = new MockHttpServletResponse();
        assertThat(BlogTheme.resolve(request, response)).isEqualTo("pinghsu");
        assertThat(response.getCookies()).isEmpty();
        assertThat(BlogTheme.resolve(null, null)).isEqualTo("pinghsu");
        assertThat(BlogTheme.resolve(request, null)).isEqualTo("pinghsu");
    }

    @Test
    void templateLookupFallsBackToPinghsuForPagesAThemeDoesNotShip() {
        assertThat(BlogTheme.templateFor("paper", "index")).isEqualTo("themes/paper/index");
        assertThat(BlogTheme.templateFor("pictorial", "post")).isEqualTo("themes/pictorial/post");
        assertThat(BlogTheme.templateFor("journal", "index")).isEqualTo("themes/journal/index");
        assertThat(BlogTheme.templateFor("journal", "weather")).isEqualTo("themes/journal/weather");
        assertThat(BlogTheme.templateFor("journal", "anniversary")).isEqualTo("themes/pinghsu/anniversary");
        assertThat(BlogTheme.templateFor("paper", "fireworks")).isEqualTo("themes/pinghsu/fireworks");
        assertThat(BlogTheme.templateFor("pictorial", "anniversary")).isEqualTo("themes/pinghsu/anniversary");
        assertThat(BlogTheme.templateFor("pinghsu", "post")).isEqualTo("themes/pinghsu/post");
        assertThat(BlogTheme.templateFor(null, "post")).isEqualTo("themes/pinghsu/post");
        assertThat(BlogTheme.templateFor("bogus", "post")).isEqualTo("themes/pinghsu/post");
    }
}
