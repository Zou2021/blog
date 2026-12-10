package com.zou.blog.web.controller.admin;

import com.zou.blog.model.domain.Options;
import com.zou.blog.model.domain.User;
import com.zou.blog.model.dto.JsonResult;
import com.zou.blog.model.dto.MaydayConst;
import com.zou.blog.service.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Collections;
import java.util.Map;
import java.util.List;
import com.zou.blog.model.domain.Menu;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class InstallControllerSecurityTest {
    private final InstallController controller = new InstallController();
    private final UserService users = mock(UserService.class);
    private final OptionsService options = mock(OptionsService.class);
    private final ArticleService articles = mock(ArticleService.class);
    private final MenuService menus = mock(MenuService.class);
    private final ThemeService themes = mock(ThemeService.class);
    private final RecordingTransactionManager transactions = new RecordingTransactionManager();
    private final Map<String, String> originalOptions = MaydayConst.OPTIONS;
    private final List<Menu> originalMenus = MaydayConst.MENUS;
    private final String originalTheme = MaydayConst.THEME_NAME;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(controller, "userService", users);
        ReflectionTestUtils.setField(controller, "optionsService", options);
        ReflectionTestUtils.setField(controller, "articleService", articles);
        ReflectionTestUtils.setField(controller, "menuService", menus);
        ReflectionTestUtils.setField(controller, "themeService", themes);
        ReflectionTestUtils.setField(controller, "transactionManager", transactions);
        ReflectionTestUtils.setField(controller, "logService", mock(LogService.class));
        when(options.selectMap()).thenReturn(Collections.emptyList());
        when(menus.findMenus()).thenReturn(Collections.emptyList());
        MaydayConst.OPTIONS = Collections.emptyMap();
    }

    @AfterEach
    void restoreGlobals() {
        MaydayConst.OPTIONS = originalOptions;
        MaydayConst.MENUS = originalMenus;
        MaydayConst.THEME_NAME = originalTheme;
    }

    @Test
    void existingUserClosesInstallationEvenWhileOptionsSnapshotIsEmpty() throws Exception {
        User owner = new User();
        owner.setUserId(9);
        when(users.findUser()).thenReturn(owner);
        assertFalse(install().isFlag());
        verify(users, never()).save(any());
        verify(options, never()).save(any());
        verifyNoInteractions(articles, themes);
    }

    @Test
    void persistedInstallFlagAlsoClosesInstallation() {
        Options flag = new Options();
        flag.setOptionName("is_install");
        flag.setOptionValue("true");
        when(options.selectMap()).thenReturn(Collections.singletonList(flag));
        assertFalse(install().isFlag());
        verify(users, never()).save(any());
    }

    @Test
    void failedDatabaseLookupFailsClosed() {
        when(users.findUser()).thenThrow(new IllegalStateException("database unavailable"));
        assertFalse(install().isFlag());
        assertEquals(1, transactions.rollbacks);
        verify(users, never()).save(any());
    }

    @Test
    void concurrentFirstInstallCreatesOnlyOneOwnerAndCommitsBeforeUnlocking() throws Exception {
        AtomicReference<User> saved = new AtomicReference<>();
        when(users.findUser()).thenAnswer(invocation -> saved.get());
        doAnswer(invocation -> {
            assertTrue(TransactionSynchronizationManager.isActualTransactionActive());
            User owner = invocation.getArgument(0);
            owner.setUserId(9);
            saved.set(owner);
            return null;
        }).when(users).save(any());
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch start = new CountDownLatch(1);
            Callable<JsonResult> call = () -> { start.await(); return install(); };
            Future<JsonResult> first = executor.submit(call);
            Future<JsonResult> second = executor.submit(call);
            start.countDown();
            assertNotEquals(first.get(10, TimeUnit.SECONDS).isFlag(), second.get(10, TimeUnit.SECONDS).isFlag());
            verify(users).save(any());
            verify(themes).saveTheme(any());
            assertEquals(0, transactions.rollbacks);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void checkedFailureRollsBackWholeInstallAndDoesNotPublishGlobals() throws Exception {
        doThrow(new Exception("option write failed")).when(options).save(any());
        Map<String, String> before = MaydayConst.OPTIONS;
        assertFalse(install().isFlag());
        assertEquals(1, transactions.rollbacks);
        assertEquals(0, transactions.commits);
        assertSame(before, MaydayConst.OPTIONS);
        verifyNoInteractions(articles, themes);
    }

    private JsonResult install() {
        return controller.execute("test", "https://example.com", "owner@example.com", "owner",
                "owner", "valid-password", "valid-password", new MockHttpServletRequest());
    }

    static class RecordingTransactionManager extends AbstractPlatformTransactionManager {
        int commits;
        int rollbacks;
        protected Object doGetTransaction() { return new Object(); }
        protected void doBegin(Object transaction, TransactionDefinition definition) { }
        protected void doCommit(DefaultTransactionStatus status) { commits++; }
        protected void doRollback(DefaultTransactionStatus status) { rollbacks++; }
    }
}
