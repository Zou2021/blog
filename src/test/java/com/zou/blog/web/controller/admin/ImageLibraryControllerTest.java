package com.zou.blog.web.controller.admin;

import com.zou.blog.model.dto.JsonResult;
import com.zou.blog.service.image.ArticleImageService;
import com.zou.blog.service.image.ImageDeleteVerifier;
import com.zou.blog.service.image.ImageLibraryService;
import com.zou.blog.service.image.ImageUploadException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class ImageLibraryControllerTest {

    private final ImageLibraryService library = mock(ImageLibraryService.class);
    private final ImageDeleteVerifier verifier = mock(ImageDeleteVerifier.class);
    private final ImageLibraryController controller =
            new ImageLibraryController(library, mock(ArticleImageService.class), verifier);
    private final MockHttpSession session = new MockHttpSession();

    @Test
    void wrongOrMissingCodeDeletesNothing() {
        doThrow(new ImageUploadException("验证码不正确，还可以再试 4 次")).when(verifier).verify(any(), any());

        JsonResult result = controller.delete("img/a.png", "123456", "v", session);

        assertThat(result.isFlag()).isFalse();
        assertThat(result.getMsg()).contains("验证码不正确");
        verify(library, never()).delete(anyString());
    }

    @Test
    void verifiedDeleteRemovesTheObject() {
        org.mockito.Mockito.when(library.referenceVersion("img/a.png")).thenReturn("version");
        JsonResult result = controller.delete("img/a.png", null, "version", session);

        assertThat(result.isFlag()).isTrue();
        verify(verifier).verify(session, null);
        verify(library).delete("img/a.png");
    }
}
