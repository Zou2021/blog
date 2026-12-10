package com.zou.blog.service.impl;

import com.zou.blog.mapper.generator.TagMapper;
import com.zou.blog.model.domain.Tag;
import com.zou.blog.model.domain.TagExample;
import com.zou.blog.service.TagValidationException;
import com.zou.blog.service.support.TagCacheInvalidator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TagServiceImplTest {

    @Mock
    private TagMapper tagMapper;

    @Mock
    private TagCacheInvalidator tagCacheInvalidator;

    private TagServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new TagServiceImpl();
        ReflectionTestUtils.setField(service, "tagMapper", tagMapper);
        ReflectionTestUtils.setField(service, "tagCacheInvalidator", tagCacheInvalidator);
    }

    @Test
    void saveNormalizesValuesAndReturnsGeneratedId() throws Exception {
        when(tagMapper.selectByExample(any())).thenReturn(Collections.emptyList());
        doAnswer(invocation -> {
            Tag inserted = invocation.getArgument(0);
            inserted.setTagId(77);
            return 1;
        }).when(tagMapper).insert(any(Tag.class));

        Tag tag = tag(null, "  Linux\u3000 Server  ", "  linux   server  ");
        Tag saved = service.save(tag);

        assertEquals(77, saved.getTagId());
        assertEquals("Linux Server", saved.getTagName());
        assertEquals("linux-server", saved.getTagUrl());
        verify(tagMapper).insert(tag);
    }

    @Test
    void saveRejectsNormalizedCaseInsensitiveDuplicateName() {
        Tag existing = tag(10, " Linux Server ", "linux-server");
        when(tagMapper.selectByExample(any())).thenReturn(Collections.singletonList(existing));

        Tag candidate = tag(null, "Ｌｉｎｕｘ   Ｓｅｒｖｅｒ", "linux-server-2");
        TagValidationException exception = assertThrows(
                TagValidationException.class,
                () -> service.save(candidate));

        assertEquals("标签名称“Linux Server”已存在", exception.getMessage());
        verify(tagMapper, never()).insert(any(Tag.class));
    }

    @Test
    void updateExcludesCurrentRecordButRejectsAnotherRecordsPath() {
        Tag current = tag(10, "Linux", "linux");
        Tag conflict = tag(11, "Server", "server");
        when(tagMapper.selectByExample(any())).thenReturn(Arrays.asList(current, conflict));

        Tag candidate = tag(10, " Linux ", " SERVER ");
        TagValidationException exception = assertThrows(
                TagValidationException.class,
                () -> service.update(candidate));

        assertEquals("标签路径“SERVER”已存在", exception.getMessage());
        verify(tagMapper, never()).updateByPrimaryKeySelective(any(Tag.class));
    }

    @Test
    void saveRejectsDuplicatePathEvenWhenNameIsDifferent() {
        Tag existing = tag(10, "Linux", "linux");
        when(tagMapper.selectByExample(any())).thenReturn(Collections.singletonList(existing));

        TagValidationException exception = assertThrows(
                TagValidationException.class,
                () -> service.save(tag(null, "Linux Server", " LINUX ")));

        assertEquals("标签路径“LINUX”已存在", exception.getMessage());
        verify(tagMapper, never()).insert(any(Tag.class));
    }

    @Test
    void updateAllowsCurrentRecordToKeepItsOwnNormalizedNameAndPath() {
        Tag current = tag(10, "Linux Server", "linux-server");
        when(tagMapper.selectByExample(any())).thenReturn(Collections.singletonList(current));
        when(tagMapper.updateByPrimaryKeySelective(any(Tag.class))).thenReturn(1);

        Tag updated = service.update(tag(10, " Linux   Server ", " linux--server "));

        assertEquals("Linux Server", updated.getTagName());
        assertEquals("linux-server", updated.getTagUrl());
        verify(tagMapper).updateByPrimaryKeySelective(updated);
    }

    @Test
    void duplicateKeyRaceIsTranslatedToClearMessage() {
        Tag concurrent = tag(20, "Kotlin", "Kotlin");
        when(tagMapper.selectByExample(any()))
                .thenReturn(Collections.emptyList())
                .thenReturn(Collections.singletonList(concurrent));
        when(tagMapper.insert(any(Tag.class)))
                .thenThrow(new DuplicateKeyException("UK_MAYDAY_TAG_NAME"));

        TagValidationException exception = assertThrows(
                TagValidationException.class,
                () -> service.save(tag(null, "Kotlin", "kotlin")));

        assertEquals("标签名称“Kotlin”已存在", exception.getMessage());
        assertTrue(exception.getCause() instanceof DuplicateKeyException);
    }

    @Test
    void resolveTagIdsReusesExistingNameValidatesIdsAndRemovesDuplicates() {
        Tag existingById = tag(5, "Java", "java");
        Tag existingByName = tag(6, "Kotlin", "kotlin");
        when(tagMapper.selectByPrimaryKey(5)).thenReturn(existingById);
        when(tagMapper.selectByExample(any()))
                .thenReturn(Collections.singletonList(existingByName));

        Long[] ids = service.resolveTagIds(new String[]{
                "5", "new:  KOTLIN  ", "5", "Kotlin"
        });

        assertArrayEquals(new Long[]{5L, 6L}, ids);
        verify(tagMapper, never()).insert(any(Tag.class));
    }

    @Test
    void resolveTagIdsCreatesNewTagBeforeReturningItsId() {
        when(tagMapper.selectByExample(any())).thenReturn(Collections.emptyList());
        doAnswer(invocation -> {
            Tag inserted = invocation.getArgument(0);
            inserted.setTagId(88);
            return 1;
        }).when(tagMapper).insert(any(Tag.class));

        Long[] ids = service.resolveTagIds(new String[]{"new:Spring AI"});

        assertArrayEquals(new Long[]{88L}, ids);
        verify(tagMapper).insert(any(Tag.class));
        verify(tagCacheInvalidator).invalidateAfterCommit(false);
    }

    @Test
    void resolveTagIdsSupportsExistingAndNewTagsInTheSameSubmission() {
        Tag existing = tag(5, "Java", "java");
        when(tagMapper.selectByPrimaryKey(5)).thenReturn(existing);
        when(tagMapper.selectByExample(any())).thenReturn(Collections.emptyList());
        doAnswer(invocation -> {
            Tag inserted = invocation.getArgument(0);
            assertNull(inserted.getTagId());
            inserted.setTagId(88);
            return 1;
        }).when(tagMapper).insert(any(Tag.class));

        Long[] ids = service.resolveTagIds(new String[]{"5", "new:Spring AI"});

        assertArrayEquals(new Long[]{5L, 88L}, ids);
        verify(tagMapper).selectByPrimaryKey(5);
        verify(tagMapper).insert(any(Tag.class));
    }

    @Test
    void resolveTagIdsRejectsDeletedExistingSelection() {
        when(tagMapper.selectByPrimaryKey(404)).thenReturn(null);

        TagValidationException exception = assertThrows(
                TagValidationException.class,
                () -> service.resolveTagIds(new String[]{"404"}));

        assertEquals("标签不存在或已删除，请刷新页面后重试", exception.getMessage());
    }

    @Test
    void findByTagUrlPreservesLiteralPlusCharacters() {
        Tag cpp = tag(9, "C++", "C++");
        when(tagMapper.selectByExample(any())).thenReturn(Collections.singletonList(cpp));

        Tag result = service.findByTagUrl("C++");

        assertEquals(cpp, result);
        ArgumentCaptor<TagExample> exampleCaptor = ArgumentCaptor.forClass(TagExample.class);
        verify(tagMapper).selectByExample(exampleCaptor.capture());
        Object queryValue = exampleCaptor.getValue().getOredCriteria().get(0)
                .getAllCriteria().get(0).getValue();
        assertEquals("C++", queryValue);
    }

    private Tag tag(Integer id, String name, String url) {
        Tag tag = new Tag();
        tag.setTagId(id);
        tag.setTagName(name);
        tag.setTagUrl(url);
        return tag;
    }
}
