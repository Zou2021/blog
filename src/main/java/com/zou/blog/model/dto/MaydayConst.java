package com.zou.blog.model.dto;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Collections;

import com.zou.blog.model.domain.Menu;
import com.zou.blog.model.domain.Options;

/**
 * 公共常量
 */
public class MaydayConst {
	/**
	 * user_session
	 */
	public static final String USER_SESSION_KEY = "user_session";
	/**
	 * 最大页码
	 */
	public static final int MAX_PAGE = 100;
	/**
	 * 每页条数上限。
	 *
	 * <p>page 一直有 MAX_PAGE 夹着，size 之前没有对应上限。</p>
	 */
	public static final int MAX_PAGE_SIZE = 100;
	/**
	 * 所有设置选项
	 */
	public static volatile Map<String, String> OPTIONS = Collections.emptyMap();
	/**
	 * 所有菜单
	 */
	public static volatile List<Menu> MENUS = Collections.emptyList();
	/**
	 * 主题
	 */
	public static volatile String THEME_NAME;

	/** Build a complete snapshot before publishing it to concurrent requests. */
	public static void replaceOptions(List<Options> options) {
		Map<String, String> snapshot = new HashMap<>();
		for (Options option : options) {
			snapshot.put(option.getOptionName(), option.getOptionValue());
		}
		OPTIONS = Collections.unmodifiableMap(snapshot);
	}

	public static void replaceMenus(List<Menu> menus) {
		MENUS = Collections.unmodifiableList(new ArrayList<>(menus));
	}
	
	/**
	 * 同一IP十秒以内重复访问同一篇文章只算一次
	 */
	public static final Integer IP_REPEAT_TIME=10;
	
	/**
     * 点击次数超过多少更新到数据库
     */
    public static final int CLICK_EXCEED = 1;
}
