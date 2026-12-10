package com.zou.blog.web.controller.front;

import com.zou.blog.service.CommentQqAvatarService;
import com.zou.blog.service.CommentQqNicknameService;
import com.zou.blog.service.PublicAiGuard;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import javax.servlet.http.Cookie;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CommentQqNicknameControllerTest {
    @Test
    void protectsTheLookupAndReturnsOnlyTheDisplayName() throws Exception {
        CommentQqNicknameService nicknames = mock(CommentQqNicknameService.class);
        when(nicknames.findNickname("123456789")).thenReturn("测试昵称");
        PublicAiGuard guard = new PublicAiGuard("", "https://blog.example");
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new CommentQqNicknameController(nicknames,
                mock(CommentQqAvatarService.class), guard)).build();

        mvc.perform(post("/api/comments/qq-nickname").param("qq", "123456789"))
                .andExpect(status().isForbidden());
        mvc.perform(lookup(guard, "12345678&foo=bar")).andExpect(status().isBadRequest());
        mvc.perform(lookup(guard, "123456789")).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().json("{\"nickname\":\"测试昵称\"}", true));
        mvc.perform(lookup(guard, "123456780")).andExpect(status().isNoContent());
        verify(nicknames).findNickname("123456789");
        verify(nicknames).findNickname("123456780");
        verifyNoMoreInteractions(nicknames);
    }

    @Test
    void avatarLookupRequiresThePageTokenAndDoesNotUseNetworkCaches() throws Exception {
        CommentQqAvatarService avatars = mock(CommentQqAvatarService.class);
        when(avatars.findAvatar("123456789")).thenReturn("data:image/png;base64,iVBORw0KGgo=");
        PublicAiGuard guard = new PublicAiGuard("", "https://blog.example");
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new CommentQqNicknameController(
                mock(CommentQqNicknameService.class), avatars, guard)).build();

        mvc.perform(post("/api/comments/qq-avatar").param("qq", "123456789"))
                .andExpect(status().isForbidden());
        mvc.perform(lookup("/api/comments/qq-avatar", guard, "http://example.com/avatar"))
                .andExpect(status().isBadRequest());
        mvc.perform(lookup("/api/comments/qq-avatar", guard, "123456789"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().json("{\"avatar\":\"data:image/png;base64,iVBORw0KGgo=\"}", true));
        verify(avatars).findAvatar("123456789");
        verifyNoMoreInteractions(avatars);
    }

    private MockHttpServletRequestBuilder lookup(PublicAiGuard guard, String qq) {
        return lookup("/api/comments/qq-nickname", guard, qq);
    }

    private MockHttpServletRequestBuilder lookup(String path, PublicAiGuard guard, String qq) {
        return post(path).param("qq", qq)
                .cookie(new Cookie("blog_client_id", "browser-test"))
                .header("Origin", "https://blog.example")
                .header("X-AI-PAGE-TOKEN", guard.issue("browser-test"));
    }
}
