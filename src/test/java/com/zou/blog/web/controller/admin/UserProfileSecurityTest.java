package com.zou.blog.web.controller.admin;

import com.zou.blog.model.domain.User;
import com.zou.blog.model.dto.MaydayConst;
import com.zou.blog.service.UserService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class UserProfileSecurityTest {
    @Test
    void boundFormCanOnlyUpdateItsSessionOwnersProfileFields() throws Exception {
        UserService users = mock(UserService.class);
        UserController controller = new UserController();
        ReflectionTestUtils.setField(controller, "userService", users);
        User owner = new User();
        owner.setUserId(7); owner.setUserName("owner"); owner.setUserPwd("unchanged-hash");
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(MaydayConst.USER_SESSION_KEY, owner);
        User refreshed = new User(); refreshed.setUserId(7); refreshed.setUserName("renamed");
        when(users.findByUserName("renamed")).thenReturn(refreshed);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller).build();
        mvc.perform(post("/admin/profile/updateProfile").session(session)
                .param("userId", "999").param("userPwd", "attacker-password")
                .param("loginEnable", "true").param("loginError", "0")
                .param("userName", "renamed").param("userDisplayName", "Display")
                .param("userEmail", "owner@example.test").param("userPortrait", "/upload/avatar.png")
                .param("userExplain", "Profile text"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.flag").value(true));
        ArgumentCaptor<User> written = ArgumentCaptor.forClass(User.class);
        verify(users).updateDatum(written.capture());
        User update = written.getValue();
        assertThat(update.getUserId()).isEqualTo(7);
        assertThat(update.getUserName()).isEqualTo("renamed");
        assertThat(update.getUserDisplayName()).isEqualTo("Display");
        assertThat(update.getUserEmail()).isEqualTo("owner@example.test");
        assertThat(update.getUserPortrait()).isEqualTo("/upload/avatar.png");
        assertThat(update.getUserExplain()).isEqualTo("Profile text");
        assertThat(update.getUserPwd()).isNull();
        assertThat(update.getLoginEnable()).isNull();
        assertThat(update.getLoginError()).isNull();
        assertThat(update.getLoginLastTime()).isNull();
        assertThat(session.getAttribute(MaydayConst.USER_SESSION_KEY)).isSameAs(refreshed);
        verify(users, never()).findUser();
    }

    @Test
    void missingSessionCannotWriteAndRefreshCannotSwitchIdentity() throws Exception {
        UserService users = mock(UserService.class);
        UserController controller = new UserController();
        ReflectionTestUtils.setField(controller, "userService", users);
        assertThat(controller.updateProfile(new User(), new MockHttpSession()).isFlag()).isFalse();
        verifyNoInteractions(users);

        User owner = new User(); owner.setUserId(7); owner.setUserName("owner");
        User other = new User(); other.setUserId(8); other.setUserName("other");
        MockHttpSession session = new MockHttpSession(); session.setAttribute(MaydayConst.USER_SESSION_KEY, owner);
        when(users.findByUserName("owner")).thenReturn(other);
        controller.updateProfile(new User(), session);
        assertThat(session.getAttribute(MaydayConst.USER_SESSION_KEY)).isSameAs(owner);
    }
}
