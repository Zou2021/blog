package com.zou.blog.service;

import java.util.List;

import com.zou.blog.model.domain.Link;

public interface LinksService {
	/**
	 * 查询所有友情链接
	 * 
	 * @return
	 */
	List<Link> findLinks();

	/**
	 * 查询友情链接，支持按名称、网址、描述筛选
	 *
	 * @param keyword
	 *            关键字
	 * @return
	 */
	List<Link> findLinks(String keyword);

	/**
	 * 根据linkId查询
	 * 
	 * @param linkId
	 *            友链id
	 * @return
	 */
	Link findByLindId(int linkId);

	/**
	 * 根据linkId查询
	 *
	 * @param linkId
	 *            友链id
	 * @return
	 */
	Link findByLinkId(int linkId);

	/**
	 * 保存
	 * 
	 * @param link
	 * @throws Exception
	 */
	public void save(Link link) throws Exception;

	/**
	 * 修改
	 * 
	 * @param link
	 */
	void update(Link link);

	/**
	 * 删除
	 * 
	 * @param linkId
	 */
	void remove(int linkId);

}
