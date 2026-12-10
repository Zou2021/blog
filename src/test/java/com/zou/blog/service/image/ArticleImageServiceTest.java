package com.zou.blog.service.image;

import com.zou.blog.config.QiniuCoverProperties;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ArticleImageServiceTest {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13};
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16};
    private static final byte[] WEBP = {'R', 'I', 'F', 'F', 1, 2, 3, 4, 'W', 'E', 'B', 'P', 'V', 'P', '8', ' '};

    private final RecordingStore store = new RecordingStore();
    private final QiniuCoverProperties properties = new QiniuCoverProperties();
    private final ArticleImageService service = new ArticleImageService(properties, store);

    @Test
    void pastedScreenshotGoesToTheImgDirectoryAndOnlyTheUrlComesBack() {
        String url = service.upload(PNG);

        assertThat(url).matches("https://media\\.example\\.com/img/[0-9a-f-]{36}\\.png");
        assertThat(store.bucket).isEqualTo("test-blog-bucket");
        assertThat(store.key).isEqualTo(url.substring("https://media.example.com/".length()));
        assertThat(store.contentType).isEqualTo("image/png");
    }

    @Test
    void extensionAndMimeFollowTheFileHeaderNotTheBrowser() {
        assertThat(service.upload(JPEG)).endsWith(".jpg");
        assertThat(store.contentType).isEqualTo("image/jpeg");
        assertThat(service.upload(WEBP)).endsWith(".webp");
        assertThat(store.contentType).isEqualTo("image/webp");
    }

    @Test
    void everyUploadGetsItsOwnObjectName() {
        assertThat(service.upload(PNG)).isNotEqualTo(service.upload(PNG));
        assertThat(store.keys).doesNotHaveDuplicates();
    }

    @Test
    void nonImageContentIsRefusedBeforeReachingQiniu() {
        byte[] html = "<html><script>alert(1)</script>".getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> service.upload(html))
                .isInstanceOf(ImageUploadException.class)
                .hasMessageContaining("只支持");
        assertThatThrownBy(() -> service.upload(new byte[0])).isInstanceOf(ImageUploadException.class);
        assertThat(store.keys).isEmpty();
    }

    @Test
    void oversizedImageIsRefused() {
        properties.getImage().setMaxBytes(8);
        assertThatThrownBy(() -> service.upload(PNG))
                .isInstanceOf(ImageUploadException.class)
                .hasMessageContaining("MB");
        assertThat(store.keys).isEmpty();
    }

    @Test
    void domainWithTrailingSlashDoesNotProduceDoubleSlash() {
        properties.getImage().setDomain("https://media.example.com/");
        assertThat(service.upload(PNG)).startsWith("https://media.example.com/img/");
    }

    private static final class RecordingStore implements ImageObjectStore {
        String bucket;
        String key;
        String contentType;
        final List<String> keys = new ArrayList<>();

        @Override
        public void put(String bucket, String key, byte[] content, String contentType) {
            this.bucket = bucket;
            this.key = key;
            this.contentType = contentType;
            keys.add(key);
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
