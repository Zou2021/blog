package com.zou.blog.service.image;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.zou.blog.config.QiniuCoverProperties;
import com.zou.blog.mapper.custom.ArticleMapperCustom;
import com.zou.blog.mapper.custom.CommentsMapper;
import com.zou.blog.model.domain.ArticleCustom;
import com.zou.blog.model.domain.Comments;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ImageReferenceFinderTest {

    @Test
    @SuppressWarnings("unchecked")
    void collectsArticlesCommentsAndSiteTemplates() {
        org.springframework.jdbc.datasource.DriverManagerDataSource source=new org.springframework.jdbc.datasource.DriverManagerDataSource(
                "jdbc:h2:mem:usage"+java.util.UUID.randomUUID()+";MODE=MySQL;DB_CLOSE_DELAY=-1","sa","");
        org.springframework.jdbc.core.JdbcTemplate db=new org.springframework.jdbc.core.JdbcTemplate(source);
        db.execute("CREATE TABLE mayday_article(id INT PRIMARY KEY,article_title VARCHAR(100),article_status INT,article_content_md VARCHAR(500),article_content VARCHAR(500),article_thumbnail VARCHAR(500))");
        db.execute("CREATE TABLE article_comments(id INT PRIMARY KEY,avatar VARCHAR(300),content VARCHAR(500))");
        db.execute("CREATE TABLE blog_image_usage(kind CHAR(1),source_id INT,object_key VARCHAR(750),PRIMARY KEY(kind,source_id,object_key))");
        String base="https://media.example.com/img/";
        db.update("INSERT INTO mayday_article VALUES(1,'发布的文章',0,'','',?),(2,'回收站文章',2,?,?,NULL)",base+"a.png","![]("+base+"a.png)","<img src=\""+base+"b.png\">");
        db.update("INSERT INTO article_comments VALUES(7,?,'你好'),(8,?,?),(9,'',?)",base+"zxf-hq/mine.jpg",base+"zxf-hq/mine.jpg",base+"b.png",base+"b.png");
        QiniuCoverProperties config=new QiniuCoverProperties();
        ImageUsageIndex index=new ImageUsageIndex(db,config,new org.springframework.jdbc.datasource.DataSourceTransactionManager(source));
        index.run(null);
        ImageReferenceFinder finder=new ImageReferenceFinder(index,config);
        Map<String, ImageReferences> refs=finder.indexed(Arrays.asList("img/a.png","img/b.png","img/zxf-hq/mine.jpg","img/zxf-hq/meet.jpg"));

        ImageReferences a = refs.get("img/a.png");
        assertThat(a.getArticles()).extracting(ImageReferences.ArticleRef::getId).containsExactly(1, 2);
        assertThat(a.describe()).containsExactly("文章《发布的文章》", "回收站文章《回收站文章》");
        ImageReferences b = refs.get("img/b.png");
        assertThat(b.getCommentIds()).containsExactly(8, 9);
        assertThat(b.describe()).contains("2 条评论正文");

        // 博主头像：评论表里是头像引用，模板里写死（身份标记按它精确匹配），两者都要算上
        ImageReferences mine = refs.get("img/zxf-hq/mine.jpg");
        assertThat(mine.getCommentAvatars()).isEqualTo(2);
        assertThat(mine.isUsedBySite()).isTrue();
        assertThat(mine.getSiteFiles()).anyMatch(file -> file.startsWith("templates/themes/pinghsu/"));
        // 恋爱页相册只在模板里出现
        assertThat(refs.get("img/zxf-hq/meet.jpg").isUsedBySite()).isTrue();
        assertThat(refs).doesNotContainKey("img/never-used.png");
    }

}
