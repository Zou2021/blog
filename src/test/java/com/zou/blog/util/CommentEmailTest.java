package com.zou.blog.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CommentEmailTest {

    @Test
    void collapsesTheDoubledQqSuffixSeenInProduction() {
        assertThat(CommentEmail.normalize("2912345678@qq.com@qq.com")).isEqualTo("2912345678@qq.com");
        assertThat(CommentEmail.normalize(" 10086@QQ.com@qq.com ")).isEqualTo("10086@QQ.com");
        assertThat(CommentEmail.normalize("1@qq.com@qq.com@qq.com")).isEqualTo("1@qq.com");
    }

    @Test
    void keepsOrdinaryAddressesUntouched() {
        assertThat(CommentEmail.normalize("someone@example.com")).isEqualTo("someone@example.com");
        assertThat(CommentEmail.normalize("a.b+tag@mail.sub-domain.cn")).isEqualTo("a.b+tag@mail.sub-domain.cn");
    }

    @Test
    void rejectsAddressesNoMailServerWouldAccept() {
        assertThat(CommentEmail.normalize(null)).isNull();
        assertThat(CommentEmail.normalize("   ")).isNull();
        assertThat(CommentEmail.normalize("@qq.com")).isNull();
        assertThat(CommentEmail.normalize("123@qq。com")).isNull();
        assertThat(CommentEmail.normalize("a@b@example.com")).isNull();
        assertThat(CommentEmail.normalize("no-at-sign")).isNull();
        assertThat(CommentEmail.normalize("x@localhost")).isNull();
    }

    @Test
    void qqFieldToleratesAPastedMailbox() {
        assertThat(CommentEmail.normalizeQq("owner@example.invalid")).isEqualTo("100000001");
        assertThat(CommentEmail.normalizeQq(" 100000001 ")).isEqualTo("100000001");
        assertThat(CommentEmail.normalizeQq(null)).isNull();
    }
}
