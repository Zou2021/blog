package com.zou.blog.service.image;

import com.zou.blog.config.QiniuCoverProperties;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ImageLibraryServiceTest {

    private final FakeStore store = new FakeStore();
    private final ImageReferenceFinder finder = mock(ImageReferenceFinder.class);
    private final ImageLibraryService service = new ImageLibraryService(store, finder, new QiniuCoverProperties());

    @Test
    void listsNewestFirstWithReferencesAndSkipsFolderPlaceholders() {
        store.items.addAll(Arrays.asList(
                new ImageObjectStore.StoredImage("img/old.png", 10, 1_000, "image/png"),
                new ImageObjectStore.StoredImage("img/zxf-hq/", 0, 5_000, "application/x-directory"),
                new ImageObjectStore.StoredImage("img/zxf-hq/mine.jpg", 2048, 3_000, "image/jpeg"),
                new ImageObjectStore.StoredImage("img/微信图片.png", 3 * 1024 * 1024, 2_000, "image/png")));
        ImageReferences refs = new ImageReferences();
        refs.addSiteFile("templates/themes/pinghsu/post.html");
        Map<String, ImageReferences> all = new HashMap<>();
        all.put("img/zxf-hq/mine.jpg", refs);
        when(finder.usedKeys()).thenReturn(all.keySet());
        when(finder.siteKeys()).thenReturn(all.keySet());
        when(finder.indexed(org.mockito.ArgumentMatchers.anyCollection())).thenReturn(all);

        List<ImageLibraryService.LibraryImage> images = service.page("", "all", 1).images;

        assertThat(images).extracting(ImageLibraryService.LibraryImage::getKey)
                .containsExactly("img/zxf-hq/mine.jpg", "img/微信图片.png", "img/old.png");
        ImageLibraryService.LibraryImage mine = images.get(0);
        assertThat(mine.getName()).isEqualTo("mine.jpg");
        assertThat(mine.getFolder()).isEqualTo("zxf-hq/");
        assertThat(mine.getReferences().isUsedBySite()).isTrue();
        assertThat(mine.getThumbnailUrl()).startsWith("https://media.example.com/img/zxf-hq/mine.jpg?imageMogr2/")
                .endsWith("/ignore-error/1");
        assertThat(mine.getSizeText()).isEqualTo("2 KB");
        ImageLibraryService.LibraryImage chinese = images.get(1);
        assertThat(chinese.getUrl()).isEqualTo("https://media.example.com/img/%E5%BE%AE%E4%BF%A1%E5%9B%BE%E7%89%87.png");
        assertThat(chinese.getSizeText()).isEqualTo("3.0 MB");
        assertThat(chinese.getReferences().isUnused()).isTrue();
    }

    @Test
    void deletesOnlyInsideTheImgDirectory() {
        service.delete("img/zxf-hq/mine.jpg");
        assertThat(store.deleted).containsExactly("test-blog-bucket:img/zxf-hq/mine.jpg");

        for (String bad : new String[]{null, "", "img/", "blog_cover/1.jpg", "img/../blog_cover/1.jpg",
                "img/zxf-hq/", "img/a\nb.png", "other/img/a.png"}) {
            assertThatThrownBy(() -> service.delete(bad)).as(String.valueOf(bad))
                    .isInstanceOf(ImageUploadException.class);
        }
        assertThat(store.deleted).hasSize(1);
    }

    private static final class FakeStore implements ImageObjectStore {
        final List<StoredImage> items = new ArrayList<>();
        final List<String> deleted = new ArrayList<>();

        @Override
        public void put(String bucket, String key, byte[] content, String contentType) {
        }

        @Override
        public List<StoredImage> list(String bucket, String prefix) {
            return items.stream().sorted(java.util.Comparator.comparingLong(StoredImage::getPutTime).reversed()).collect(java.util.stream.Collectors.toList());
        }

        @Override
        public void delete(String bucket, String key) {
            deleted.add(bucket + ":" + key);
        }
    }
}
