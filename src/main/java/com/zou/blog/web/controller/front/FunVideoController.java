package com.zou.blog.web.controller.front;

import com.zou.blog.service.FunVideoFeedService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.concurrent.TimeUnit;

@Slf4j
@RestController
@RequestMapping("/api/fun")
public class FunVideoController {

    private final FunVideoFeedService videoFeedService;

    public FunVideoController(FunVideoFeedService videoFeedService) {
        this.videoFeedService = videoFeedService;
    }

    @GetMapping("/video")
    public ResponseEntity<FunVideoResponse> randomVideo() {
        try {
            FunVideoFeedService.PreparedVideo preparedVideo = videoFeedService.nextVideo();
            return noStore(HttpStatus.OK, FunVideoResponse.success(
                    preparedVideo.getNickname(),
                    preparedVideo.getDescription(),
                    preparedVideo.getVideoUrl()
            ));
        } catch (FunVideoFeedService.VideoFeedException ex) {
            log.warn("随机视频获取失败: {}", ex.getMessage());
            return noStore(HttpStatus.BAD_GATEWAY, FunVideoResponse.error(ex.getMessage()));
        }
    }

    private ResponseEntity<FunVideoResponse> noStore(HttpStatus status, FunVideoResponse body) {
        return ResponseEntity.status(status)
                .cacheControl(CacheControl.maxAge(0, TimeUnit.SECONDS).noStore())
                .body(body);
    }

    public static class FunVideoResponse {
        private final Integer code;
        private final String msg;
        private final String nickname;
        private final String desc;
        private final String video;

        private FunVideoResponse(Integer code, String msg, String nickname, String desc, String video) {
            this.code = code;
            this.msg = msg;
            this.nickname = nickname;
            this.desc = desc;
            this.video = video;
        }

        public static FunVideoResponse success(String nickname, String desc, String video) {
            return new FunVideoResponse(200, "ok", nickname, desc, video);
        }

        public static FunVideoResponse error(String message) {
            return new FunVideoResponse(502, message, null, null, null);
        }

        public Integer getCode() {
            return code;
        }

        public String getMsg() {
            return msg;
        }

        public String getNickname() {
            return nickname;
        }

        public String getDesc() {
            return desc;
        }

        public String getVideo() {
            return video;
        }
    }
}
