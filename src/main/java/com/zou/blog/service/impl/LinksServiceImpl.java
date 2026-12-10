package com.zou.blog.service.impl;

import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.zou.blog.mapper.generator.LinkMapper;
import com.zou.blog.model.domain.Link;
import com.zou.blog.model.domain.LinkExample;
import com.zou.blog.service.LinksService;

import cn.hutool.core.util.StrUtil;

@Service
@Transactional(rollbackFor = RuntimeException.class)
public class LinksServiceImpl implements LinksService {

	private static final String DISPLAY_ORDER = "link_sort desc, link_created_at desc, link_id desc";

	@Autowired
	private LinkMapper linkMapper;

	@Override
	public List<Link> findLinks() {
		return findLinks(null);
	}

	@Override
	public List<Link> findLinks(String keyword) {
		LinkExample example = new LinkExample();
		example.setOrderByClause(DISPLAY_ORDER);
		if (StrUtil.isNotBlank(keyword)) {
			String likeKeyword = "%" + keyword.trim() + "%";
			example.or().andLinkNameLike(likeKeyword);
			example.or().andLinkUrlLike(likeKeyword);
			example.or().andLinkDescribeLike(likeKeyword);
		}
		return linkMapper.selectByExample(example);
	}

	@Override
	public Link findByLindId(int linkId) {
		return findByLinkId(linkId);
	}

	@Override
	public Link findByLinkId(int linkId) {
		return linkMapper.selectByPrimaryKey(linkId);
	}

	@Override
	public void save(Link link) throws Exception {
		linkMapper.insertSelective(link);
	}

	@Override
	public void update(Link link) {
		linkMapper.updateByPrimaryKeySelective(link);
	}

	@Override
	public void remove(int linkId) {
		linkMapper.deleteByPrimaryKey(linkId);
	}

}
