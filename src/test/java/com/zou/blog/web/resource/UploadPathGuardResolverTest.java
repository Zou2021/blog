package com.zou.blog.web.resource;

import com.zou.blog.config.WebMvcConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.support.StaticWebApplicationContext;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.handler.SimpleUrlHandlerMapping;
import org.springframework.web.servlet.resource.PathResourceResolver;
import org.springframework.web.servlet.resource.ResourceHttpRequestHandler;
import org.springframework.web.servlet.resource.ResourceResolverChain;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class UploadPathGuardResolverTest {
    private final UploadPathGuardResolver resolver = new UploadPathGuardResolver();

    @ParameterizedTest
    @ValueSource(strings = {"CON", "con.jpg", "2026/9/NuL.png", "AUX .jpg", "COM1.txt",
            "LPT9.png", "COM¹.png", "CONIN$", "CONOUT$.jpg", "\\\\host\\share\\image.png",
            "//host/share/image.png", "\\\\?\\C:\\image.png", "C:/image.png", "C:image.png",
            "image.png:stream", "image.png::$DATA", "../image.png", "2026/./image.png",
            "2026/9/image.png.", "2026/9/image.png ", "image.png;anything", "%00image.png",
            "%43%4f%4e.jpg", "image.png%3astream", "%5c%5chost%5cshare", "%2f%2fhost/share",
            "%252e%252e/image.png", "image%", "2026//image.png", "image%0d.png"})
    void rejectsBeforeCallingAnyFilesystemResolver(String path) {
        ResourceResolverChain chain = mock(ResourceResolverChain.class);
        Resource location = mock(Resource.class);
        assertNull(resolver.resolveResource(null, path, Collections.singletonList(location), chain));
        assertNull(resolver.resolveUrlPath(path, Collections.singletonList(location), chain));
        verifyNoInteractions(chain, location);
    }

    @Test
    void checksOriginalUriEvenWhenSpringAlreadyNormalizedTheLookupPath() {
        ResourceResolverChain chain = mock(ResourceResolverChain.class);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/upload/\\\\host\\share/image.png");
        assertNull(resolver.resolveResource(request, "host/share/image.png", Collections.emptyList(), chain));
        verifyNoInteractions(chain);
    }

    @Test
    void allowsOrdinaryAndEncodedHistoricalUploadNames() {
        for (String path : Arrays.asList("2026/9/a45f12_small.png", "2026/09/婚礼 照片.jpg",
                "2026/9/photo%20one.jpg", "2026/9/photo+one.png", "2026/9/COM10.png",
                "2026/9/auxiliary.png", "2026/9/%E5%A9%9A%E7%A4%BC.jpg")) {
            assertTrue(UploadPathGuardResolver.isSafePath(path), path);
        }
    }

    @Test
    void rejectsDevicesThroughTheActualResourceHandlerAndStillServesUploads(@TempDir Path directory)
            throws Exception {
        Path image = directory.resolve("photo.png");
        Files.write(image, "image-content".getBytes(StandardCharsets.UTF_8));
        ResourceHttpRequestHandler handler = new ResourceHttpRequestHandler();
        handler.setLocations(Collections.singletonList(new FileSystemResource(directory.toFile().toString() + "/")));
        handler.setResourceResolvers(Arrays.asList(resolver, new PathResourceResolver()));
        handler.afterPropertiesSet();

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/upload/CON.png");
        request.setAttribute(HandlerMapping.PATH_WITHIN_HANDLER_MAPPING_ATTRIBUTE, "CON.png");
        MockHttpServletResponse blocked = new MockHttpServletResponse();
        handler.handleRequest(request, blocked);
        assertEquals(404, blocked.getStatus());

        request.setRequestURI("/upload/photo.png");
        request.setAttribute(HandlerMapping.PATH_WITHIN_HANDLER_MAPPING_ATTRIBUTE, "photo.png");
        MockHttpServletResponse allowed = new MockHttpServletResponse();
        handler.handleRequest(request, allowed);
        assertEquals(200, allowed.getStatus());
        assertEquals("image-content", allowed.getContentAsString());
    }

    @Test
    void uploadMappingInstallsGuardBeforePathResolver() {
        StaticWebApplicationContext context = new StaticWebApplicationContext();
        MockServletContext servlet = new MockServletContext();
        context.setServletContext(servlet);
        ResourceHandlerRegistry registry = new ResourceHandlerRegistry(context, servlet);
        new WebMvcConfig().addResourceHandlers(registry);
        SimpleUrlHandlerMapping mapping = ReflectionTestUtils.invokeMethod(registry, "getHandlerMapping");
        assertNotNull(mapping);
        ResourceHttpRequestHandler handler = (ResourceHttpRequestHandler) mapping.getUrlMap().get("/upload/**");
        assertTrue(handler.getResourceResolvers().get(0) instanceof UploadPathGuardResolver);
        assertTrue(handler.getResourceResolvers().get(1) instanceof PathResourceResolver);
    }
}
