-- Blog only. Check non-empty duplicate URLs before applying the unique indexes.
ALTER TABLE mayday_article
  ADD COLUMN article_search_text LONGTEXT NULL COMMENT '正文可见文字',
  ADD COLUMN unique_article_path VARCHAR(255) GENERATED ALWAYS AS (NULLIF(article_url,'')) VIRTUAL,
  ADD UNIQUE INDEX uk_article_path (unique_article_path);
ALTER TABLE mayday_category
  ADD COLUMN unique_category_path VARCHAR(255) GENERATED ALWAYS AS (NULLIF(category_url,'')) VIRTUAL,
  ADD UNIQUE INDEX uk_category_path (unique_category_path);
ALTER TABLE article_comments
  ADD COLUMN audit_work_kind TINYINT GENERATED ALWAYS AS (CASE
    WHEN LOCATE('|',COALESCE(ip,''))=0 THEN IF(is_visible=1,0,1)
    WHEN LOCATE('|',SUBSTRING(ip,LOCATE('|',ip)+1))=0 THEN 0
    WHEN LTRIM(SUBSTRING(ip,LOCATE('|',ip)+1)) LIKE '[已转人工] %' THEN 0
    WHEN BINARY SUBSTRING_INDEX(ip,'|',-1)='0' THEN IF(is_visible IS NULL OR is_visible=0,1,0)
    WHEN BINARY SUBSTRING_INDEX(ip,'|',-1)='7' THEN IF(is_visible IS NULL OR is_visible=1,1,0)
    WHEN BINARY SUBSTRING_INDEX(ip,'|',-1)='6' THEN IF(is_visible IS NULL OR is_visible=0,2,0)
    WHEN BINARY SUBSTRING_INDEX(ip,'|',-1)='5' THEN IF(is_visible IS NULL OR is_visible=1,2,0)
    WHEN BINARY SUBSTRING_INDEX(ip,'|',-1) IN ('1','2','3','4') THEN 0
    ELSE 3 END) STORED,
  ADD INDEX idx_comment_work_id (audit_work_kind,id);

CREATE TABLE IF NOT EXISTS blog_image_usage (
  kind CHAR(1) CHARACTER SET ascii NOT NULL COMMENT '文章、评论正文或头像',
  source_id INT NOT NULL COMMENT '来源记录',
  object_key VARCHAR(750) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL COMMENT '图片对象名，空值标识已索引来源',
  PRIMARY KEY (kind,source_id,object_key), INDEX idx_blog_image_key (object_key)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC DEFAULT CHARSET=utf8mb4;
