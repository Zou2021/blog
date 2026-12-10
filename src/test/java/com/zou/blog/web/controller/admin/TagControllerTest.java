package com.zou.blog.web.controller.admin;

import com.zou.blog.model.domain.Tag;
import com.zou.blog.service.TagService;
import com.zou.blog.service.TagValidationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class TagControllerTest {

    @Mock
    private TagService tagService;

    private TagController controller;

    @BeforeEach
    void setUp() {
        controller = new TagController();
        ReflectionTestUtils.setField(controller, "tagService", tagService);
    }

    @Test
    void duplicateSaveReturnsExplicitFlashMessage() throws Exception {
        Tag tag = tag(null, "Linux", "linux");
        doThrow(new TagValidationException("标签名称“Linux”已存在"))
                .when(tagService).save(tag);
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        String view = controller.save(tag, redirect);

        assertEquals("redirect:/admin/tag", view);
        assertEquals("标签名称“Linux”已存在", redirect.getFlashAttributes().get("error"));
    }

    @Test
    void successfulUpdateReturnsSuccessMessage() throws Exception {
        Tag tag = tag(8, "Java", "java");
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        String view = controller.save(tag, redirect);

        assertEquals("redirect:/admin/tag", view);
        assertEquals("标签修改成功", redirect.getFlashAttributes().get("message"));
        verify(tagService).update(tag);
    }

    private Tag tag(Integer id, String name, String url) {
        Tag tag = new Tag();
        tag.setTagId(id);
        tag.setTagName(name);
        tag.setTagUrl(url);
        return tag;
    }
}
