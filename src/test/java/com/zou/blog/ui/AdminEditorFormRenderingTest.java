package com.zou.blog.ui;

import com.zou.blog.model.domain.ArticleCustom;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;
import java.util.Map;
import static org.assertj.core.api.Assertions.assertThat;

class AdminEditorFormRenderingTest {
    @Test
    void editAssociationsRenderSelectedBeforeJavascriptAndAllowEmptyAssociations() {
        Map<String,Object> model = AdminLayoutSnapshots.previewModels().get("admin_edit_article");
        ArticleCustom article = (ArticleCustom)model.get("articleCustom");
        article.setCategorys("1,2"); article.setTags("1,11");
        Document html = Jsoup.parse(AdminLayoutSnapshots.render("admin/admin_edit_article", model));
        assertThat(html.select("#categorySelect option[selected]").eachAttr("value")).containsExactly("1","2");
        assertThat(html.select("#tagSelect option[selected]").eachAttr("value")).containsExactly("1","11");
        assertThat(html.selectFirst("#articleFrom").attr("data-save-url")).isEqualTo("/admin/article/new/save");
        article.setCategorys(null); article.setTags(null);
        Document empty = Jsoup.parse(AdminLayoutSnapshots.render("admin/admin_edit_article", model));
        assertThat(empty.select("#categorySelect option[selected], #tagSelect option[selected]")).isEmpty();
    }
}
