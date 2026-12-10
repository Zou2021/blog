package com.zou.blog.web.controller.front;

import com.zou.blog.service.image.CommentPhotoRateLimiter;
import com.zou.blog.service.image.CommentPhotoService;
import com.zou.blog.service.image.ImageUploadException;
import org.junit.jupiter.api.Test;
import java.util.Arrays;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class CommentPhotoPartsTest {
    private final CommentPhotoService photos = mock(CommentPhotoService.class);
    private final CommentPhotoParts parts = new CommentPhotoParts();
    private final UUID id = UUID.randomUUID();
    private final byte[] head = new byte[CommentPhotoParts.PART_BYTES];
    private final int size = head.length + 5;

    @Test
    void retriesAfterLostPartOrLostFinalResponseStoreOneByteIdenticalImage() {
        byte[] tail = {1, 2, 3, 4, 5};
        byte[] expected = Arrays.copyOf(head, size);
        System.arraycopy(tail, 0, expected, head.length, tail.length);
        when(photos.upload(any(), eq("visitor"))).thenAnswer(call -> {
            assertThat((byte[])call.getArgument(0)).isEqualTo(expected);
            return "photo.gif";
        });
        for (int i = 0; i < 2; i++) assertThat(parts.accept(id, "visitor", size, 0, head, photos)).isNull();
        byte[] changed = head.clone();
        changed[5] = 1;
        assertThatThrownBy(() -> parts.accept(id, "visitor", size, 0, changed, photos))
                .isInstanceOf(ImageUploadException.class);
        for (int i = 0; i < 2; i++)
            assertThat(parts.accept(id, "visitor", size, head.length, tail, photos)).isEqualTo("photo.gif");
        verify(photos, times(1)).upload(any(), eq("visitor"));
    }

    @Test
    void boundsAndCancellationApplyBeforeCallingStorage() {
        assertThatThrownBy(() -> parts.accept(id, "a", Integer.MAX_VALUE, 0, head, photos))
                .isInstanceOf(CommentPhotoService.TooLargeException.class);
        parts.accept(id, "a", size, 0, head, photos);
        assertThatThrownBy(() -> parts.accept(id, "b", size, head.length, new byte[5], photos))
                .isInstanceOf(CommentPhotoParts.Expired.class);
        for (int i = 1; i < 4; i++) parts.accept(UUID.randomUUID(), "a", size, 0, head, photos);
        assertThatThrownBy(() -> parts.accept(UUID.randomUUID(), "a", size, 0, head, photos))
                .isInstanceOf(CommentPhotoRateLimiter.RateLimitedException.class);
        parts.cancel(id, "a");
        assertThatThrownBy(() -> parts.accept(id, "a", size, head.length, new byte[5], photos))
                .isInstanceOf(CommentPhotoParts.Expired.class);
        assertThat(parts.accept(UUID.randomUUID(), "a", size, 0, head, photos)).isNull();
        verifyNoInteractions(photos);
    }
}
