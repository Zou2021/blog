package com.zou.blog.web.controller.front;

import com.zou.blog.model.domain.Music;
import com.zou.blog.service.MusicService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 前台播放列表接口。只吐播放器用得到的字段。
 */
@RestController
@RequestMapping("/api/music")
public class MusicApiController {

    private final MusicService musicService;

    public MusicApiController(MusicService musicService) {
        this.musicService = musicService;
    }

    @GetMapping("/playlist")
    public List<Map<String, Object>> playlist() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Music music : musicService.playlist()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", music.getId());
            item.put("title", music.getTitle());
            item.put("artist", music.getArtist());
            item.put("album", music.getAlbum());
            item.put("cover", music.getCoverUrl());
            item.put("url", music.getAudioUrl());
            item.put("duration", music.getDuration());
            result.add(item);
        }
        return result;
    }
}
