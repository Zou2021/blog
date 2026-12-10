package com.zou.blog.web.controller.front;

import com.total.ai.AiAdmission;
import com.zou.blog.service.CommentQqAvatarService;
import com.zou.blog.service.CommentQqNicknameService;
import com.zou.blog.service.PublicAiGuard;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import java.util.Collections;
import java.util.Map;
import java.util.function.Function;

@RestController
public class CommentQqNicknameController {
    private final CommentQqNicknameService nicknames;
    private final CommentQqAvatarService avatars;
    private final PublicAiGuard guard;
    private final AiAdmission lookups = new AiAdmission(3000, 8);
    private final AiAdmission avatarLookups = new AiAdmission(3000, 8);

    public CommentQqNicknameController(CommentQqNicknameService nicknames, CommentQqAvatarService avatars,
            PublicAiGuard guard) {
        this.nicknames = nicknames;
        this.avatars = avatars;
        this.guard = guard;
    }

    @PostMapping("/api/comments/qq-nickname")
    public ResponseEntity<Map<String, String>> findNickname(@RequestParam("qq") String qq,
                                                            HttpServletRequest request) {
        return lookup(qq, request, lookups, "nickname", nicknames::findNickname);
    }

    @PostMapping("/api/comments/qq-avatar")
    public ResponseEntity<Map<String, String>> findAvatar(@RequestParam("qq") String qq,
                                                          HttpServletRequest request) {
        return lookup(qq, request, avatarLookups, "avatar", avatars::findAvatar);
    }

    private ResponseEntity<Map<String, String>> lookup(String qq, HttpServletRequest request,
            AiAdmission budget, String field, Function<String, String> resolve) {
        guard.verify(request);
        if (!CommentQqNicknameService.isValidQq(qq)) {
            return ResponseEntity.badRequest().cacheControl(CacheControl.noStore()).build();
        }
        try (AiAdmission.Lease ignored = budget.acquire(CommentPhotoController.clientIp(request), 12, 120, 2)) {
            String value = resolve.apply(qq);
            if (value == null) return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
            return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                    .body(Collections.singletonMap(field, value));
        } catch (AiAdmission.Limit limited) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).cacheControl(CacheControl.noStore()).build();
        }
    }
}
