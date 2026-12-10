package com.zou.blog.service.impl;

import com.zou.blog.util.CommentOrigin;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 博主的留言和回复都不参与 AI 回复，且全站只有一套身份判定。
 *
 * <p>留言只需要 QQ、昵称、内容，博主从不登录后台，所以 owner: 前缀几乎不会
 * 出现在他自己的留言上。QQ 在提交时决定头像，身份就落在 avatar 上；只认前缀
 * 会漏判——2026-09-10 实测博主留言 2592 收到了 AI 回复 2593。</p>
 */
class BloggerSkipsAiReplyContractTest {

    private static final String AI_SERVICE =
            "src/main/java/com/zou/blog/service/impl/AiCommentServiceImpl.java";
    private static final String AI_PACKAGE =
            "src/main/java/com/zou/blog/service/impl/aicomment/";

    @Test
    void bloggerIsRecognisedWithoutLoginBecauseQqDecidesTheAvatar() {
        assertEquals(CommentOrigin.ROLE_OWNER,
                CommentOrigin.role("2.24.86.206||3", CommentOrigin.OWNER_AVATAR),
                "未登录的博主留言必须判成博主");
        assertEquals(CommentOrigin.ROLE_OWNER,
                CommentOrigin.role(CommentOrigin.owner("1.2.3.4"), "http://p1.music.126.net/x.jpg"),
                "登录态的博主留言仍是博主");
    }

    @Test
    void visitorsAndSpouseAreNotBloggers() {
        assertEquals(CommentOrigin.ROLE_GUEST,
                CommentOrigin.role("1.2.3.4", "https://q1.qlogo.cn/g?b=qq&nk=368134683&s=100"));
        assertEquals(CommentOrigin.ROLE_SPOUSE,
                CommentOrigin.role("1.2.3.4", CommentOrigin.SPOUSE_AVATAR),
                "夫人是夫人，她的留言照常有 AI 回复");
        assertEquals(CommentOrigin.ROLE_GUEST, CommentOrigin.role(null, null));
    }

    @Test
    void aiServiceAsksTheOneRuleInsteadOfRollingItsOwn() throws IOException {
        // 2026-10-10 起身份判定在 CommentAuthorRole，跳过 AI 回复在 AiCommentWorkflow；其余拆分代码也都在 aicomment 包里
        String role = readSource(AI_PACKAGE + "CommentAuthorRole.java");
        String workflow = readSource(AI_PACKAGE + "AiCommentWorkflow.java");
        String service = readSource(AI_SERVICE) + readPackageSources(AI_PACKAGE);

        assertTrue(role.contains("CommentOrigin.role(comment.getIp(), comment.getAvatar())"),
                "身份应统一问 CommentOrigin.role");
        assertTrue(workflow.contains("boolean bloggerComment = isBlogger(comment)"),
                "跳过 AI 回复应基于同一套判定");
        // 历史上这里各自比对过 owner: 前缀和固定邮箱，是同一个问题的第二、第三种答案
        assertFalse(service.contains("CommentOrigin.isOwner(comment.getIp())"),
                "不应再单独比对 owner: 前缀");
        assertFalse(service.contains("BLOGGER_WIFE_EMAIL"),
                "不应再单独比对夫人邮箱");
    }

    @Test
    void identityRuleExistsInExactlyOnePlacePlusItsSqlMirror() throws IOException {
        String origin = readSource("src/main/java/com/zou/blog/util/CommentOrigin.java");
        assertFalse(origin.contains("isOwnerComment"),
                "不该为 AI 单开一个判定方法，role() 已经能回答");
    }

    /** 包里每个 .java 文件拼在一起：新拆出的类也逃不过下面的「不许另立一套身份判定」检查。 */
    private static String readPackageSources(String dir) throws IOException {
        Path root = Paths.get(dir);
        if (!Files.exists(root)) {
            root = Paths.get("blog").resolve(dir);
        }
        StringBuilder all = new StringBuilder();
        try (java.util.stream.Stream<Path> files = Files.list(root)) {
            for (Path file : (Iterable<Path>) files.filter(f -> f.toString().endsWith(".java")).sorted()::iterator) {
                all.append(new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
            }
        }
        return all.toString();
    }

    private static String readSource(String path) throws IOException {
        Path file = Paths.get(path);
        if (!Files.exists(file)) {
            file = Paths.get("blog").resolve(path);
        }
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }
}
