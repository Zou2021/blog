package com.zou.blog.util;

import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;

import org.springframework.util.Assert;

import com.zou.blog.model.domain.ArticleCustom;
import com.zou.blog.model.dto.MaydayConst;
import com.sun.syndication.feed.rss.Channel;
import com.sun.syndication.feed.rss.Description;
import com.sun.syndication.feed.rss.Item;
import com.sun.syndication.io.FeedException;
import com.sun.syndication.io.WireFeedOutput;

public class MaydayUtil {
	/**
	 * 推送百度
	 * 
	 * @param blog_url
	 *            在搜索资源平台验证的站点
	 * @param token
	 *            在搜索资源平台申请的推送用的准入密钥
	 * @param urls
	 *            文章路径
	 * @return
	 */
	public static String baiduPost(String blogUrl, String token, String urls) {
		StringBuilder result = new StringBuilder();
		PrintWriter out = null;
		BufferedReader br = null;
		HttpURLConnection conn = null;
		try {
			// URL编码参数，防止注入攻击
			String encodedBlogUrl = java.net.URLEncoder.encode(blogUrl, "UTF-8");
			String encodedToken = java.net.URLEncoder.encode(token, "UTF-8");
			URL url = new URL("http://data.zz.baidu.com/urls?site=" + encodedBlogUrl + "&token=" + encodedToken);
			// 打开和url之间的连接
			conn = (HttpURLConnection) url.openConnection();
			// 设置连接超时和读取超时
			conn.setConnectTimeout(10000);
			conn.setReadTimeout(10000);
			// 设置通用的请求属性
			conn.setRequestProperty("User-Agent", "curl/7.12.1");
			conn.setRequestProperty("Host", "data.zz.baidu.com");
			conn.setRequestProperty("Content-Type", "text/plain");
			// 动态计算Content-Length
			byte[] urlBytes = urls.trim().getBytes("UTF-8");
			conn.setRequestProperty("Content-Length", String.valueOf(urlBytes.length));
			// 设置是否向httpUrlConnection输出，设置是否从httpUrlConnection读入
			conn.setDoOutput(true);
			conn.setDoInput(true);
			// 获取URLConnection对象对应的输出流
			out = new PrintWriter(new OutputStreamWriter(conn.getOutputStream(), "UTF-8"));
			// 发送请求参数即数据
			out.print(urls.trim());
			// 缓冲数据
			out.flush();
			// 获取响应码
			int responseCode = conn.getResponseCode();
			if (responseCode == HttpURLConnection.HTTP_OK) {
				// 获取URLConnection对象对应的输入流
				InputStream is = conn.getInputStream();
				// 构造一个字符流缓存
				br = new BufferedReader(new InputStreamReader(is, "UTF-8"));
				String line;
				while ((line = br.readLine()) != null) {
					result.append(line);
				}
				// 关闭流
				is.close();
			} else {
				// 记录错误响应
				result.append("Error: HTTP ").append(responseCode);
			}
		} catch (Exception e) {
			// 使用日志记录而不是打印堆栈跟踪
			throw new RuntimeException("百度推送失败: " + e.getMessage(), e);
		} finally {
			// 使用try-with-resources模式确保资源关闭
			if (out != null) {
				out.close();
			}
			if (br != null) {
				try {
					br.close();
				} catch (IOException e) {
					// 忽略关闭异常
				}
			}
			// 断开连接
			if (conn != null) {
				conn.disconnect();
			}
		}
		return result.toString();
	}

	/**
	 * 转换文件大小
	 * 
	 * @param size
	 * @return
	 */
	public static String parseSize(long size) {
		if (size < 1024) {
			return String.valueOf(size) + "B";
		} else {
			size = size / 1024;
		}
		if (size < 1024) {
			return String.valueOf(size) + "KB";
		} else {
			size = size / 1024;
		}
		if (size < 1024) {
			size = size * 100;
			return String.valueOf((size / 100)) + "." + String.valueOf((size % 100)) + "MB";
		} else {
			size = size * 100 / 1024;
			return String.valueOf((size / 100)) + "." + String.valueOf((size % 100)) + "GB";
		}
	}

	/**
	 * 获取文件长和宽
	 *
	 * @param file
	 *            file
	 * @return String
	 */
	public static String getImageWh(File file) {
		try (FileInputStream input = new FileInputStream(file)) {
			BufferedImage image = ImageIO.read(input);
			return image == null ? "" : image.getWidth() + "x" + image.getHeight();
		} catch (Exception e) {
			e.printStackTrace();
			return "";
		}
	}
	/**
	 * 生成rss
	 * @param articles
	 * @return
	 */
	public static String buildRss(List<ArticleCustom> articles)throws FeedException{
		 Assert.notEmpty(articles, "posts must not be empty");
		 Channel channel=new Channel();
		 channel.setFeedType("rss_2.0");
		 if(MaydayConst.OPTIONS.get("blog_name")==null) {
			 channel.setTitle("");
		 }else {
			 channel.setTitle(MaydayConst.OPTIONS.get("blog_name"));
		 }
		 if(MaydayConst.OPTIONS.get("blog_url")==null) {
			 channel.setLink("");
		 }else {
			 channel.setLink(MaydayConst.OPTIONS.get("blog_url"));
		 }
		 if(MaydayConst.OPTIONS.get("blog_url")==null) {
			 channel.setUri("");
		 }else {
			 channel.setUri(MaydayConst.OPTIONS.get("blog_url"));
		 }
		 String seoDescribe = MaydayConst.OPTIONS.get("seo_describe");
		 if(seoDescribe==null || seoDescribe.trim().isEmpty()) {
			 channel.setDescription(SeoMeta.DEFAULT_SITE_DESCRIPTION);
		 }else {
			 channel.setDescription(MaydayConst.OPTIONS.get("seo_describe"));
		 }
		channel.setLanguage("zh-CN");
		List<Item> items=new ArrayList<>();
		for (int i = 0; i < articles.size(); i++) {
			Item item=new Item();
			Description descr = new Description();
			item.setTitle(articles.get(i).getArticleTitle());
			item.setLink(MaydayConst.OPTIONS.get("blog_url")+"/post/"+articles.get(i).getArticleUrl());
			item.setPubDate(articles.get(i).getArticleNewstime());
			descr.setValue(articles.get(i).getArticleContent());
			item.setDescription(descr);
			items.add(item);
		}
		channel.setItems(items);
        WireFeedOutput out = new WireFeedOutput();
        return out.outputString(channel);
	}
	
}
