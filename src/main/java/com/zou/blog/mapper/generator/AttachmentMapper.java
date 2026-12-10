package com.zou.blog.mapper.generator;

import com.zou.blog.model.domain.Attachment;
import com.zou.blog.model.domain.AttachmentExample;
import java.util.List;

public interface AttachmentMapper {
	int deleteByPrimaryKey(Integer id);

	int insert(Attachment record);

	List<Attachment> selectByExample(AttachmentExample example);

	Attachment selectByPrimaryKey(Integer id);

}