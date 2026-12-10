package com.zou.blog.web.controller.admin;

import com.zou.blog.model.domain.Attachment;
import com.zou.blog.service.AttachmentService;
import com.zou.blog.service.LogService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class AttachmentLifecycleTest {
    @TempDir Path directory;
    private final AttachmentController controller = new AttachmentController();
    private final AttachmentService attachments = mock(AttachmentService.class);
    private final LogService logs = mock(LogService.class);
    private String previousHome;

    @BeforeEach void setup() throws Exception {
        previousHome = System.getProperty("user.home");
        System.setProperty("user.home", directory.toString());
        Files.createDirectories(directory.resolve("mayday/upload"));
        ReflectionTestUtils.setField(controller, "attachmentService", attachments);
        ReflectionTestUtils.setField(controller, "logService", logs);
    }
    @AfterEach void restore() { System.setProperty("user.home", previousHome); }

    @Test void missingThumbnailDoesNotPreventRemovingOriginalOrDatabaseRow() throws Exception {
        Attachment attachment = attachment("/upload/original.png", "/upload/missing-small.png");
        Files.write(directory.resolve("mayday/upload/original.png"), new byte[]{1});
        when(attachments.findById(1)).thenReturn(attachment);
        assertThat(controller.deleteAttachment(1, new MockHttpServletRequest()).isFlag()).isTrue();
        assertThat(directory.resolve("mayday/upload/original.png")).doesNotExist();
        verify(attachments).deleteAttachment(1);
    }

    @Test void missingOriginalStillRemovesThumbnailAndDatabaseRow() throws Exception {
        when(attachments.findById(1)).thenReturn(attachment("/upload/gone.png", "/upload/small.png"));
        Files.write(directory.resolve("mayday/upload/small.png"), new byte[]{1});
        assertThat(controller.deleteAttachment(1, new MockHttpServletRequest()).isFlag()).isTrue();
        assertThat(directory.resolve("mayday/upload/small.png")).doesNotExist();
        verify(attachments).deleteAttachment(1);
    }

    @Test void bothPathsAreValidatedBeforeAnyFileIsDeleted() throws Exception {
        Path original = directory.resolve("mayday/upload/original.png");
        Path outside = directory.resolve("mayday/private.txt");
        Files.write(original, new byte[]{1}); Files.write(outside, new byte[]{2});
        when(attachments.findById(1)).thenReturn(attachment("/upload/original.png", "/upload/../private.txt"));
        assertThat(controller.deleteAttachment(1, new MockHttpServletRequest()).isFlag()).isFalse();
        assertThat(original).exists(); assertThat(outside).exists();
        verify(attachments, never()).deleteAttachment(anyInt());
    }

    @Test void invalidImageAndDatabaseFailureCleanUpOnlyTheNewUpload() throws Exception {
        Path prior = directory.resolve("mayday/upload/prior.png"); Files.write(prior, new byte[]{1});
        MockMultipartFile invalid = new MockMultipartFile("file", "bad.png", "image/png", new byte[]{1,2,3});
        assertThat(controller.uploadAttachment(invalid, new MockHttpServletRequest()).isFlag()).isFalse();
        assertThat(fileCount()).isEqualTo(1);
        doThrow(new IllegalStateException("database unavailable")).when(attachments).save(any());
        assertThat(controller.uploadAttachment(png(), new MockHttpServletRequest()).isFlag()).isFalse();
        assertThat(fileCount()).isEqualTo(1);
        assertThat(prior).exists();
    }

    @Test void logFailureAfterSuccessfulSaveKeepsReferencedImages() throws Exception {
        doThrow(new IllegalStateException("log unavailable")).when(logs).save(any());
        assertThat(controller.uploadAttachment(png(), new MockHttpServletRequest()).isFlag()).isTrue();
        assertThat(fileCount()).isEqualTo(2);
        verify(attachments).save(any());
    }

    private long fileCount() throws Exception {
        try (Stream<Path> files = Files.walk(directory.resolve("mayday/upload"))) {
            return files.filter(Files::isRegularFile).count();
        }
    }
    private MockMultipartFile png() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", bytes);
        return new MockMultipartFile("file", "photo.png", "image/png", bytes.toByteArray());
    }
    private Attachment attachment(String original, String thumbnail) {
        Attachment result = new Attachment(); result.setPicturePath(original); result.setPictureSmallPath(thumbnail);
        return result;
    }
}
