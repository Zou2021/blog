package com.zou.blog.web;

import com.zou.blog.service.cover.CoverListingException;
import com.zou.blog.service.cover.QiniuCoverService;
import com.zou.blog.web.controller.admin.CoverController;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.server.ResponseStatusException;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CoverControllerTest {

    @Test
    void rendersTheChooserWithTheListedCoversAndCurrentSelection() {
        QiniuCoverService service = mock(QiniuCoverService.class);
        when(service.listCovers(true)).thenReturn(Collections.emptyList());
        ExtendedModelMap model = new ExtendedModelMap();

        String view = new CoverController(service).choice("articleThumbnail",
                "  https://media.example.com/blog_cover/8.jpg ", true, model);

        assertEquals("admin/part/open_cover_choice", view);
        assertEquals("articleThumbnail", model.get("target"));
        assertEquals("https://media.example.com/blog_cover/8.jpg", model.get("selected"));
        assertEquals(Collections.emptyList(), model.get("covers"));
        verify(service).listCovers(true);
    }

    @Test
    void rejectsTargetsThatCouldBreakOutOfTheParentPageSelector() {
        QiniuCoverService service = mock(QiniuCoverService.class);
        CoverController controller = new CoverController(service);
        for (String target : new String[]{"a'),alert(1)//", "x\"y", "1abc", "a b"}) {
            assertThrows(ResponseStatusException.class,
                    () -> controller.choice(target, null, false, new ExtendedModelMap()), target);
        }
        verify(service, never()).listCovers(false);
    }

    @Test
    void listingFailureBecomesAVisibleMessage() {
        QiniuCoverService service = mock(QiniuCoverService.class);
        when(service.listCovers(false)).thenThrow(new CoverListingException("读取七牛封面目录失败（HTTP 401）"));
        ExtendedModelMap model = new ExtendedModelMap();

        new CoverController(service).choice("articleThumbnail", null, false, model);

        assertEquals("读取七牛封面目录失败（HTTP 401）", model.get("error"));
        assertTrue(((List<?>) model.get("covers")).isEmpty());
        assertEquals("", model.get("selected"));
    }
}
