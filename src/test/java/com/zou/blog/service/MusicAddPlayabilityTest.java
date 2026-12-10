package com.zou.blog.service;

import com.zou.blog.mapper.custom.MusicMapper;
import com.zou.blog.model.domain.Music;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestTemplate;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 一键添加：访客放不了整首的歌（版权受限、只有 30 秒试听）直接拒绝，不入库。 */
class MusicAddPlayabilityTest {

    @Test
    void songThatOnlyYieldsATrialIsRefusedAndNotStored() throws Exception {
        MusicMapper mapper = mock(MusicMapper.class);
        MusicPlaybackProbe probe = mock(MusicPlaybackProbe.class);
        when(probe.probe(anyString(), any())).thenReturn(unplayable("只能取到约 30 秒的试听片段，不是完整歌曲"));
        MusicService service = new MusicService(mapper, detail("老街", 318_000), probe);

        assertThatThrownBy(() -> service.addFromNetease("133998"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("《老街》")
                .hasMessageContaining("30 秒的试听片段")
                .hasMessageContaining("没有添加");
        verify(mapper, never()).insert(any(Music.class));
    }

    @Test
    void playableSongIsStoredWithTheOuterLink() throws Exception {
        MusicMapper mapper = mock(MusicMapper.class);
        MusicPlaybackProbe probe = mock(MusicPlaybackProbe.class);
        when(probe.probe(anyString(), any())).thenReturn(playable());
        MusicService service = new MusicService(mapper, detail("起风了", 325_000), probe);

        Music added = service.addFromNetease("1330348068");

        assertThat(added.getAudioUrl()).isEqualTo("https://music.163.com/song/media/outer/url?id=1330348068.mp3");
        verify(probe).probe("https://music.163.com/song/media/outer/url?id=1330348068.mp3", 325);
        verify(mapper).insert(added);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static RestTemplate detail(String name, int durationMillis) {
        Map song = new HashMap();
        song.put("name", name);
        song.put("duration", durationMillis);
        song.put("artists", Collections.singletonList(Collections.singletonMap("name", "歌手")));
        song.put("album", new HashMap());
        Map body = new HashMap();
        body.put("songs", Collections.singletonList(song));
        RestTemplate rest = mock(RestTemplate.class);
        when(rest.exchange(anyString(), eq(HttpMethod.GET), any(HttpEntity.class), eq(Map.class)))
                .thenReturn(ResponseEntity.ok(body));
        return rest;
    }

    private static MusicPlaybackProbe.Result playable() {
        return MusicPlaybackProbe.Result.playable();
    }

    private static MusicPlaybackProbe.Result unplayable(String reason) {
        return MusicPlaybackProbe.Result.unplayable(reason);
    }
}
