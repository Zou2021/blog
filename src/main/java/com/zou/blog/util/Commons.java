package com.zou.blog.util;

import java.net.URLEncoder;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

import com.github.pagehelper.PageInfo;
import com.zou.blog.model.dto.MaydayConst;

import cn.hutool.core.date.DateUtil;
import cn.hutool.core.util.StrUtil;

@Component
public class Commons {

    /**
     * 显示分类
     *
     * @param categorysUrl  分类URL
     * @param categorysName 分类名称
     * @return
     */
    public static String show_categories(String categorysUrl, String categorysName) throws Exception {
        StringBuffer sb = new StringBuffer();
        if (StrUtil.isNotBlank(categorysUrl) && StrUtil.isNotBlank(categorysName)) {
            String[] categoryUrl = categorysUrl.split(",");
            String[] categoryName = categorysName.split(",");
            // 确保两个数组长度一致，防止索引越界
            int length = Math.min(categoryUrl.length, categoryName.length);
            for (int i = 0; i < length; i++) {
                if (StrUtil.isNotBlank(categoryUrl[i]) && StrUtil.isNotBlank(categoryName[i])) {
                    sb.append("<a href=\"/category/" + URLEncoder.encode(categoryUrl[i].trim(), "UTF-8") + "\">" + categoryName[i].trim() + "</a>");
                }
            }
        }
        return sb.toString();
    }

    /**
     * 显示标签
     *
     * @return
     * @throws Exception
     */
    public static String show_tags(String tagsUrl, String tagsName) throws Exception {
        StringBuffer sb = new StringBuffer();
        if (StrUtil.isNotBlank(tagsUrl) && StrUtil.isNotBlank(tagsName)) {
            String[] tagUrl = tagsUrl.split(",");
            String[] tagName = tagsName.split(",");
            // 确保两个数组长度一致，防止索引越界
            int length = Math.min(tagUrl.length, tagName.length);
            for (int i = 0; i < length; i++) {
                if (StrUtil.isNotBlank(tagUrl[i]) && StrUtil.isNotBlank(tagName[i])) {
                    String encodedUrl = URLEncoder.encode(tagUrl[i].trim(), "UTF-8")
                            .replace("+", "%20");
                    String escapedName = HtmlUtils.htmlEscape(tagName[i].trim(), "UTF-8");
                    sb.append("<a href=\"/tags/")
                            .append(encodedUrl)
                            .append("\">")
                            .append(escapedName)
                            .append("</a>");
                }
            }
        }
        return sb.toString();
    }

    /**
     * 判断分页中是否有数据
     *
     * @param paginator
     * @return
     */
    public static boolean is_empty(PageInfo paginator) {
        return paginator == null || (paginator.getList() == null) || (paginator.getList().size() == 0);
    }

    /**
     * 获取年份
     *
     * @return 年份
     */
    /** 模板里用：文章封面换成通栏大图尺寸（七牛以外的地址原样返回）。 */
    public static String banner(String url) {
        return QiniuImageUrlUtil.banner(url);
    }

    public static String bannerSmall(String url) {
        return QiniuImageUrlUtil.bannerSmall(url);
    }

    /** 模板里用：文章卡片封面的 srcset（480/600/720 三档），七牛以外的地址返回 null。 */
    public static String coverSrcset(String url) {
        return QiniuImageUrlUtil.cardSrcset(url);
    }

    public static int getYear() {
        return DateUtil.year(new Date());
    }

    /**
     * pinghsu主题 获取社交链接
     *
     * @return
     */
    public static Map<String, String> social() {
        final String prefix = "pinghsu_";
        Map<String, String> map = new HashMap<>();
        map.put("weibo", MaydayConst.OPTIONS.get(prefix + "weibo"));
        map.put("zhihu", MaydayConst.OPTIONS.get(prefix + "zhihu"));
        map.put("github", MaydayConst.OPTIONS.get(prefix + "github"));
        map.put("twitter", MaydayConst.OPTIONS.get(prefix + "twitter"));
        if (StrUtil.isNotEmpty(MaydayConst.OPTIONS.get(prefix + "qq"))) {
            map.put("qq", "http://wpa.qq.com/msgrd?v=3&uin=" + MaydayConst.OPTIONS.get(prefix + "qq") + "&site=qq&menu=yes");
        }
        if (StrUtil.isNotEmpty(MaydayConst.OPTIONS.get(prefix + "email"))) {
            map.put("email", "mailto:" + MaydayConst.OPTIONS.get(prefix + "email"));
        }
        if ("rss_open".equals(MaydayConst.OPTIONS.get(prefix + "rss"))) {
            map.put("rss", MaydayConst.OPTIONS.get("blog_url") + "/index.xml");
        }
        return map;
    }
}
