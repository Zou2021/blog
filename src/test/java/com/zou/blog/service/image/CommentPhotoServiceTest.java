package com.zou.blog.service.image;

import com.zou.blog.config.QiniuCoverProperties;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CommentPhotoServiceTest {

    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16};
    private static final byte[] GIF = {'G', 'I', 'F', '8', '9', 'a', 1, 0, 1, 0};
    private static final byte[] BMP = new byte[40];

    static {
        BMP[0] = 'B';
        BMP[1] = 'M';
    }

    private final List<String> keys = new ArrayList<>();
    private final List<String> clients = new ArrayList<>();
    private final QiniuCoverProperties properties = new QiniuCoverProperties();
    // 2026-09-30 17:00 UTC = 北京时间 10 月 1 日 01:00，目录按北京时间走
    private final Clock clock = Clock.fixed(Instant.parse("2026-09-30T17:00:00Z"), ZoneOffset.UTC);
    private final CommentPhotoRateLimiter limiter = new CommentPhotoRateLimiter(clock) {
        @Override
        public synchronized void acquire(String client) {
            clients.add(client);
        }
    };
    private final CommentPhotoService service = new CommentPhotoService(properties, new RecordingStore(), limiter, clock);

    @Test
    void visitorPhotoGoesToItsOwnMonthlyFolderNotTheOwnersImgDirectory() {
        String url = service.upload(JPEG, "1.2.3.4");

        assertThat(url).matches("https://media\\.example\\.com/comment-img/202610/[0-9a-f-]{36}\\.jpg");
        assertThat(keys).hasSize(1);
        assertThat(keys.get(0)).startsWith("test-blog-bucket:comment-img/202610/").endsWith(".jpg|image/jpeg");
        assertThat(clients).containsExactly("1.2.3.4");
    }

    @Test
    void gifKeepsItsFormat() {
        assertThat(service.upload(GIF, "c")).endsWith(".gif");
        assertThat(keys.get(0)).endsWith("|image/gif");
    }

    @Test
    void invalidUploadsAreRejectedBeforeCountingAgainstTheLimit() {
        assertThatThrownBy(() -> service.upload("<svg onload=alert(1)>".getBytes(StandardCharsets.UTF_8), "c"))
                .isInstanceOf(ImageUploadException.class).hasMessageContaining("只支持");
        assertThatThrownBy(() -> service.upload(BMP, "c")).hasMessageContaining("只支持");
        assertThatThrownBy(() -> service.upload(new byte[0], "c")).isInstanceOf(ImageUploadException.class);
        properties.getImage().setCommentMaxBytes(4);
        assertThatThrownBy(() -> service.upload(JPEG, "c")).isInstanceOf(CommentPhotoService.TooLargeException.class);
        assertThat(clients).isEmpty();
        assertThat(keys).isEmpty();
    }

    private final class RecordingStore implements ImageObjectStore {
        @Override
        public void put(String bucket, String key, byte[] content, String contentType) {
            keys.add(bucket + ":" + key + "|" + contentType);
        }

        @Override
        public List<StoredImage> list(String bucket, String prefix) {
            return new ArrayList<>();
        }

        @Override
        public void delete(String bucket, String key) {
        }
    }
}
