package com.zou.blog.web.advice;

import com.zou.blog.service.SiteSidebarService;
import com.zou.blog.util.BlogTheme;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BlogThemeModelAdviceTest {

    @Test
    void journalReusesSidebarDataOnlyForItsPublicPages() {
        SiteSidebarService sidebar = mock(SiteSidebarService.class);
        SiteSidebarService.Snapshot snapshot = SiteSidebarService.Snapshot.empty();
        when(sidebar.snapshot()).thenReturn(snapshot);
        BlogThemeModelAdvice advice = new BlogThemeModelAdvice(sidebar);
        for (String path : new String[]{"/", "/post/a-note", "/weather/fragment"}) {
            MockHttpServletRequest request = new MockHttpServletRequest();
            request.setParameter(BlogTheme.PREVIEW_PARAM, BlogTheme.JOURNAL);
            request.setRequestURI(path);
            ExtendedModelMap model = new ExtendedModelMap();
            advice.exposeTheme(request, new MockHttpServletResponse(), model);
            assertThat(model.get(BlogThemeModelAdvice.FIREFLY_KEY)).isSameAs(snapshot);
            assertThat(model.get("blogTheme")).isEqualTo("journal");
        }
        for (String path : new String[]{"/admin/themes", "/api/comments"}) {
            MockHttpServletRequest request = new MockHttpServletRequest();
            request.setParameter(BlogTheme.PREVIEW_PARAM, BlogTheme.JOURNAL);
            request.setRequestURI(path);
            ExtendedModelMap model = new ExtendedModelMap();
            advice.exposeTheme(request, new MockHttpServletResponse(), model);
            assertThat(model.containsAttribute(BlogThemeModelAdvice.FIREFLY_KEY)).isFalse();
        }
    }

    @Test
    void exposesResolvedThemeToModelAndRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter(BlogTheme.PREVIEW_PARAM, "pictorial");
        request.setRequestURI("/archives");
        MockHttpServletResponse response = new MockHttpServletResponse();
        ExtendedModelMap model = new ExtendedModelMap();

        new BlogThemeModelAdvice(mock(SiteSidebarService.class)).exposeTheme(request, response, model);

        assertThat(model.get("blogTheme")).isEqualTo("pictorial");
        assertThat(model.get("currentPath")).isEqualTo("/archives");
        assertThat(request.getAttribute(BlogTheme.REQUEST_ATTRIBUTE)).isEqualTo("pictorial");
        assertThat(response.getCookie(BlogTheme.PREVIEW_COOKIE)).isNotNull();
    }

    @Test
    void defaultsToConfiguredThemeWithoutPreview() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        ExtendedModelMap model = new ExtendedModelMap();
        new BlogThemeModelAdvice(mock(SiteSidebarService.class)).exposeTheme(request, new MockHttpServletResponse(), model);
        assertThat(model.get("blogTheme")).isEqualTo(BlogTheme.configured());
    }

    @Test
    void fireflySidebarDataOnlyForFrontPagesInThatTheme() {
        SiteSidebarService sidebar = mock(SiteSidebarService.class);
        SiteSidebarService.Snapshot snapshot = SiteSidebarService.Snapshot.empty();
        when(sidebar.snapshot()).thenReturn(snapshot);
        BlogThemeModelAdvice advice = new BlogThemeModelAdvice(sidebar);

        MockHttpServletRequest front = new MockHttpServletRequest();
        front.setParameter(BlogTheme.PREVIEW_PARAM, BlogTheme.FIREFLY);
        front.setRequestURI("/");
        ExtendedModelMap frontModel = new ExtendedModelMap();
        advice.exposeTheme(front, new MockHttpServletResponse(), frontModel);
        assertThat(frontModel.get(BlogThemeModelAdvice.FIREFLY_KEY)).isSameAs(snapshot);

        MockHttpServletRequest admin = new MockHttpServletRequest();
        admin.setParameter(BlogTheme.PREVIEW_PARAM, BlogTheme.FIREFLY);
        admin.setRequestURI("/admin/article");
        ExtendedModelMap adminModel = new ExtendedModelMap();
        advice.exposeTheme(admin, new MockHttpServletResponse(), adminModel);
        assertThat(adminModel.containsAttribute(BlogThemeModelAdvice.FIREFLY_KEY)).isFalse();

        SiteSidebarService other = mock(SiteSidebarService.class);
        MockHttpServletRequest galaxy = new MockHttpServletRequest();
        galaxy.setParameter(BlogTheme.PREVIEW_PARAM, BlogTheme.GALAXY);
        galaxy.setRequestURI("/");
        new BlogThemeModelAdvice(other).exposeTheme(galaxy, new MockHttpServletResponse(), new ExtendedModelMap());
        verify(other, never()).snapshot();
    }
}
