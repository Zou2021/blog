-- 博客初始化表结构。请导入到新建的空数据库。
/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!50503 SET NAMES utf8mb4 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;

--
-- Table structure for table `article_comments`
--

DROP TABLE IF EXISTS `article_comments`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `article_comments` (
  `id` smallint NOT NULL AUTO_INCREMENT,
  `nickname` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '昵称',
  `email` varchar(50) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT '邮箱',
  `content` text CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci COMMENT '内容',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `blog_id` int DEFAULT NULL COMMENT '所属博客id，1为留言板的评论',
  `is_visible` tinyint DEFAULT NULL COMMENT '0:不可见，1:可见',
  `avatar` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT '头像',
  `blog_url` varchar(50) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT '所属博客路径，用于审核评论',
  `province` varchar(20) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT '省份',
  `ip` varchar(512) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT '来访者IP地址',
  `update_time` datetime DEFAULT NULL COMMENT '修改时间',
  `sort` int DEFAULT NULL COMMENT '排序，数值越大优先展示',
  `parent_id` int DEFAULT NULL COMMENT '评论的父节点id，-1则是首节点',
  `parent_name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '评论的父节点昵称',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE KEY `COMMENT_ID` (`id`) USING BTREE,
  KEY `idx_comments_blog_visible_parent_sort_time` (`blog_id`,`is_visible`,`parent_id`,`sort`,`create_time`),
  `audit_work_kind` TINYINT GENERATED ALWAYS AS (CASE
    WHEN LOCATE('|',COALESCE(ip,''))=0 THEN IF(is_visible=1,0,1)
    WHEN LOCATE('|',SUBSTRING(ip,LOCATE('|',ip)+1))=0 THEN 0
    WHEN LTRIM(SUBSTRING(ip,LOCATE('|',ip)+1)) LIKE '[已转人工] %' THEN 0
    WHEN BINARY SUBSTRING_INDEX(ip,'|',-1)='0' THEN IF(is_visible IS NULL OR is_visible=0,1,0)
    WHEN BINARY SUBSTRING_INDEX(ip,'|',-1)='7' THEN IF(is_visible IS NULL OR is_visible=1,1,0)
    WHEN BINARY SUBSTRING_INDEX(ip,'|',-1)='6' THEN IF(is_visible IS NULL OR is_visible=0,2,0)
    WHEN BINARY SUBSTRING_INDEX(ip,'|',-1)='5' THEN IF(is_visible IS NULL OR is_visible=1,2,0)
    WHEN BINARY SUBSTRING_INDEX(ip,'|',-1) IN ('1','2','3','4') THEN 0
    ELSE 3 END) STORED,
  KEY `idx_comment_work_id` (`audit_work_kind`,`id`),
  KEY `idx_comments_parent_time` (`parent_id`,`create_time`),
  KEY `idx_comments_visible_time` (`is_visible`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci ROW_FORMAT=COMPACT COMMENT='博客评论表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `article_comments`
--

LOCK TABLES `article_comments` WRITE;
/*!40000 ALTER TABLE `article_comments` DISABLE KEYS */;
/*!40000 ALTER TABLE `article_comments` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `email_notification`
--

DROP TABLE IF EXISTS `email_notification`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `email_notification` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `idempotency_key` varchar(128) COLLATE utf8mb4_general_ci NOT NULL,
  `notification_type` varchar(48) COLLATE utf8mb4_general_ci NOT NULL,
  `comment_id` int DEFAULT NULL,
  `recipient` varchar(255) COLLATE utf8mb4_general_ci NOT NULL,
  `subject` varchar(255) COLLATE utf8mb4_general_ci NOT NULL,
  `html_content` mediumtext COLLATE utf8mb4_general_ci NOT NULL,
  `status` varchar(20) COLLATE utf8mb4_general_ci NOT NULL DEFAULT 'PENDING',
  `retry_count` int NOT NULL DEFAULT '0',
  `max_retries` int NOT NULL DEFAULT '3',
  `next_retry_time` datetime DEFAULT NULL,
  `last_error` varchar(1000) COLLATE utf8mb4_general_ci DEFAULT NULL,
  `sent_time` datetime DEFAULT NULL,
  `create_time` datetime NOT NULL,
  `update_time` datetime NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_email_notification_idempotency` (`idempotency_key`),
  KEY `idx_email_notification_retry` (`status`,`next_retry_time`),
  KEY `idx_email_notification_comment` (`comment_id`,`notification_type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `email_notification`
--

LOCK TABLES `email_notification` WRITE;
/*!40000 ALTER TABLE `email_notification` DISABLE KEYS */;
/*!40000 ALTER TABLE `email_notification` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `love`
--

DROP TABLE IF EXISTS `love`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `love` (
  `id` int NOT NULL,
  `count` int NOT NULL,
  PRIMARY KEY (`id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci ROW_FORMAT=DYNAMIC;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `love`
--

LOCK TABLES `love` WRITE;
/*!40000 ALTER TABLE `love` DISABLE KEYS */;
/*!40000 ALTER TABLE `love` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `mayday_article`
--

DROP TABLE IF EXISTS `mayday_article`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `mayday_article` (
  `id` int NOT NULL,
  `user_id` int DEFAULT NULL COMMENT '发表用户',
  `article_content` longtext CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci COMMENT '文章内容html格式',
  `article_content_md` longtext CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci COMMENT '文章内容Markdown格式',
  `article_newstime` datetime DEFAULT NULL COMMENT '发布时间',
  `article_status` int DEFAULT NULL COMMENT '文章状态 0已发布1草稿2回收站',
  `article_summary` varchar(1024) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '文章摘要',
  `article_thumbnail` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT '略缩图',
  `article_title` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '文章标题',
  `article_type` int DEFAULT NULL COMMENT '文章类型0原创1转载',
  `article_post` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT 'post文章 page页面',
  `article_comment` int DEFAULT NULL COMMENT '是否开启评论 0开启1不开启',
  `article_updatetime` datetime DEFAULT NULL COMMENT '文章最后修改时间',
  `article_url` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT '文章路径',
  `article_views` bigint DEFAULT NULL COMMENT '访问量统计',
  PRIMARY KEY (`id`) USING BTREE,
  `article_search_text` LONGTEXT NULL COMMENT '正文可见文字',
  `unique_article_path` VARCHAR(255) GENERATED ALWAYS AS (NULLIF(article_url,'')) VIRTUAL,
  UNIQUE KEY `uk_article_path` (`unique_article_path`),
  UNIQUE KEY `MAYDAY_ARTICLE_ID` (`id`) USING BTREE,
  KEY `MAYDAY_ARTICLE_USERID` (`user_id`) USING BTREE,
  KEY `idx_sidebar_query` (`article_status`,`article_post`,`article_newstime`),
  KEY `idx_hot_articles` (`article_status`,`article_post`,`article_views`),
  FULLTEXT KEY `ft_idx_title_content` (`article_title`,`article_content`) /*!50100 WITH PARSER `ngram` */ 
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci ROW_FORMAT=DYNAMIC;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `mayday_article`
--

LOCK TABLES `mayday_article` WRITE;
/*!40000 ALTER TABLE `mayday_article` DISABLE KEYS */;
/*!40000 ALTER TABLE `mayday_article` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `mayday_article_category`
--

DROP TABLE IF EXISTS `mayday_article_category`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `mayday_article_category` (
  `article_id` int NOT NULL,
  `category_id` bigint NOT NULL,
  KEY `MAYDAY_ARTILE_ID` (`article_id`) USING BTREE,
  KEY `MAYDAY_ARTILE_CATEGORY_ID` (`category_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb3 ROW_FORMAT=DYNAMIC;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `mayday_article_category`
--

LOCK TABLES `mayday_article_category` WRITE;
/*!40000 ALTER TABLE `mayday_article_category` DISABLE KEYS */;
/*!40000 ALTER TABLE `mayday_article_category` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `mayday_article_tag`
--

DROP TABLE IF EXISTS `mayday_article_tag`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `mayday_article_tag` (
  `article_id` int NOT NULL,
  `tag_id` bigint NOT NULL,
  KEY `MAYDAY_ARTILE_ID` (`article_id`) USING BTREE,
  KEY `MAYDAY_ARTILE_TAG_ID` (`tag_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb3 ROW_FORMAT=DYNAMIC;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `mayday_article_tag`
--

LOCK TABLES `mayday_article_tag` WRITE;
/*!40000 ALTER TABLE `mayday_article_tag` DISABLE KEYS */;
/*!40000 ALTER TABLE `mayday_article_tag` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `mayday_attachment`
--

DROP TABLE IF EXISTS `mayday_attachment`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `mayday_attachment` (
  `id` int NOT NULL AUTO_INCREMENT,
  `picture_name` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT '图片名称',
  `picture_path` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT '图片路径',
  `picture_small_path` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT '略缩图',
  `picture_type` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT '图片类型',
  `picture_create_date` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT '上传时间',
  `picture_size` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT '文件大小',
  `picture_suffix` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT '后缀',
  `picture_wh` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT '尺寸',
  PRIMARY KEY (`id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb3 ROW_FORMAT=DYNAMIC;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `mayday_attachment`
--

LOCK TABLES `mayday_attachment` WRITE;
/*!40000 ALTER TABLE `mayday_attachment` DISABLE KEYS */;
/*!40000 ALTER TABLE `mayday_attachment` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `mayday_category`
--

DROP TABLE IF EXISTS `mayday_category`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `mayday_category` (
  `category_id` int NOT NULL AUTO_INCREMENT,
  `category_name` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT '分类名称',
  `category_url` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT '分类路径',
  `category_describe` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT '描述',
  `unique_category_path` VARCHAR(255) GENERATED ALWAYS AS (NULLIF(category_url,'')) VIRTUAL,
  UNIQUE KEY `uk_category_path` (`unique_category_path`),
  PRIMARY KEY (`category_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb3 ROW_FORMAT=DYNAMIC;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `mayday_category`
--

LOCK TABLES `mayday_category` WRITE;
/*!40000 ALTER TABLE `mayday_category` DISABLE KEYS */;
/*!40000 ALTER TABLE `mayday_category` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `mayday_link`
--

DROP TABLE IF EXISTS `mayday_link`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `mayday_link` (
  `link_id` int NOT NULL AUTO_INCREMENT,
  `link_name` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '名称',
  `link_url` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '路径',
  `link_logo` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '链接logo',
  `link_describe` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '描述',
  `link_sort` int NOT NULL DEFAULT 1 COMMENT '排序值，越大越靠前',
  `link_created_at` datetime(6) DEFAULT CURRENT_TIMESTAMP(6) COMMENT '创建时间，历史记录可能缺失',
  PRIMARY KEY (`link_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC;
-- Existing installations. Pending submissions are isolated from published links, including during rollback.
CREATE TABLE IF NOT EXISTS mayday_link_application (
    application_id INT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    link_name VARCHAR(255) NOT NULL,
    link_url VARCHAR(255) COLLATE utf8mb4_bin NOT NULL,
    link_logo VARCHAR(255) NOT NULL,
    link_describe VARCHAR(255) NOT NULL,
    UNIQUE KEY uk_friend_application_url (link_url)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `mayday_link`
--

LOCK TABLES `mayday_link` WRITE;
/*!40000 ALTER TABLE `mayday_link` DISABLE KEYS */;
/*!40000 ALTER TABLE `mayday_link` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `mayday_logs`
--

DROP TABLE IF EXISTS `mayday_logs`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `mayday_logs` (
  `log_id` int NOT NULL AUTO_INCREMENT,
  `log_title` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT '标题',
  `log_content` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT '内容',
  `log_ip` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT 'ip',
  `log_date` datetime DEFAULT NULL COMMENT '时间',
  PRIMARY KEY (`log_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb3 ROW_FORMAT=DYNAMIC;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `mayday_logs`
--

LOCK TABLES `mayday_logs` WRITE;
/*!40000 ALTER TABLE `mayday_logs` DISABLE KEYS */;
/*!40000 ALTER TABLE `mayday_logs` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `mayday_menu`
--

DROP TABLE IF EXISTS `mayday_menu`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `mayday_menu` (
  `menu_id` int NOT NULL AUTO_INCREMENT,
  `menu_icon` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '菜单图标',
  `menu_name` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT '菜单名称',
  `menu_sort` int DEFAULT NULL COMMENT '排序',
  `menu_target` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT '打开方式',
  `menu_url` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT '菜单路径',
  PRIMARY KEY (`menu_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci ROW_FORMAT=DYNAMIC;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `mayday_menu`
--

LOCK TABLES `mayday_menu` WRITE;
/*!40000 ALTER TABLE `mayday_menu` DISABLE KEYS */;
/*!40000 ALTER TABLE `mayday_menu` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `mayday_options`
--

DROP TABLE IF EXISTS `mayday_options`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `mayday_options` (
  `option_name` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci NOT NULL COMMENT '设置名',
  `option_value` longtext CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci COMMENT '设置内容',
  PRIMARY KEY (`option_name`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb3 ROW_FORMAT=DYNAMIC;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `mayday_options`
--

LOCK TABLES `mayday_options` WRITE;
/*!40000 ALTER TABLE `mayday_options` DISABLE KEYS */;
/*!40000 ALTER TABLE `mayday_options` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `mayday_tag`
--

DROP TABLE IF EXISTS `mayday_tag`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `mayday_tag` (
  `tag_id` int NOT NULL AUTO_INCREMENT,
  `tag_name` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT '标签名称',
  `tag_url` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT '标签路径',
  PRIMARY KEY (`tag_id`) USING BTREE,
  UNIQUE KEY `UK_MAYDAY_TAG_NAME` (`tag_name`),
  UNIQUE KEY `UK_MAYDAY_TAG_URL` (`tag_url`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb3 ROW_FORMAT=DYNAMIC;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `mayday_tag`
--

LOCK TABLES `mayday_tag` WRITE;
/*!40000 ALTER TABLE `mayday_tag` DISABLE KEYS */;
/*!40000 ALTER TABLE `mayday_tag` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `mayday_theme`
--

DROP TABLE IF EXISTS `mayday_theme`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `mayday_theme` (
  `id` int NOT NULL AUTO_INCREMENT,
  `theme_name` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT '主题名(url)',
  `theme_describe` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT '主题描述',
  `theme_img` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT '主题预览图',
  `theme_status` int DEFAULT '0' COMMENT '0未启用1已启用',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  PRIMARY KEY (`id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb3 ROW_FORMAT=DYNAMIC;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `mayday_theme`
--

LOCK TABLES `mayday_theme` WRITE;
/*!40000 ALTER TABLE `mayday_theme` DISABLE KEYS */;
/*!40000 ALTER TABLE `mayday_theme` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `mayday_user`
--

DROP TABLE IF EXISTS `mayday_user`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `mayday_user` (
  `user_id` int NOT NULL AUTO_INCREMENT,
  `login_enable` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT '0' COMMENT '是否禁用登录',
  `login_error` int DEFAULT NULL COMMENT '登录失败次数',
  `login_last_time` datetime DEFAULT NULL COMMENT '最后登录时间',
  `user_portrait` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT '头像',
  `user_explain` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT '说明',
  `user_display_name` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT '显示名称',
  `user_email` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT '邮箱',
  `user_name` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT '用户名',
  `user_pwd` varchar(255) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL COMMENT '密码',
  PRIMARY KEY (`user_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb3 ROW_FORMAT=DYNAMIC;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `mayday_user`
--

LOCK TABLES `mayday_user` WRITE;
/*!40000 ALTER TABLE `mayday_user` DISABLE KEYS */;
/*!40000 ALTER TABLE `mayday_user` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `userinfo`
--

DROP TABLE IF EXISTS `userinfo`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `userinfo` (
  `id` int NOT NULL,
  `username` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci DEFAULT NULL,
  `createtime` datetime DEFAULT NULL,
  `updatetime` datetime DEFAULT NULL,
  PRIMARY KEY (`id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci ROW_FORMAT=DYNAMIC;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `userinfo`
--

LOCK TABLES `userinfo` WRITE;
/*!40000 ALTER TABLE `userinfo` DISABLE KEYS */;
/*!40000 ALTER TABLE `userinfo` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Dumping events for database 'myblog'
--

--
-- Dumping routines for database 'myblog'
--
/*!50003 DROP PROCEDURE IF EXISTS `UpdateAllCommentRootIds` */;
/*!50003 SET @saved_cs_client      = @@character_set_client */ ;
/*!50003 SET @saved_cs_results     = @@character_set_results */ ;
/*!50003 SET @saved_col_connection = @@collation_connection */ ;
/*!50003 SET character_set_client  = utf8mb4 */ ;
/*!50003 SET character_set_results = utf8mb4 */ ;
/*!50003 SET collation_connection  = utf8mb4_0900_ai_ci */ ;
/*!50003 SET @saved_sql_mode       = @@sql_mode */ ;
/*!50003 SET sql_mode              = 'ONLY_FULL_GROUP_BY,STRICT_TRANS_TABLES,NO_ZERO_IN_DATE,NO_ZERO_DATE,ERROR_FOR_DIVISION_BY_ZERO,NO_ENGINE_SUBSTITUTION' */ ;
DELIMITER ;;
CREATE DEFINER=`root`@`%` PROCEDURE `UpdateAllCommentRootIds`()
BEGIN
    DECLARE counter INT DEFAULT 0;
    DECLARE remaining INT;
    
    -- 初始化根节点
    UPDATE article_comments 
    SET root_parent_id = id 
    WHERE parent_id = -1 
    AND root_parent_id IS NULL;
    
    -- 循环更新嵌套评论
    SET counter = 0;
    SET remaining = (SELECT COUNT(*) FROM article_comments WHERE root_parent_id IS NULL);
    
    WHILE remaining > 0 AND counter < 20 DO
        -- 直接更新子节点
        UPDATE article_comments child
        JOIN article_comments parent ON child.parent_id = parent.id
        SET child.root_parent_id = parent.root_parent_id
        WHERE parent.root_parent_id IS NOT NULL
        AND child.root_parent_id IS NULL;
        
        SET counter = counter + 1;
        SET remaining = (SELECT COUNT(*) FROM article_comments WHERE root_parent_id IS NULL);
    END WHILE;
    
    -- 处理剩余未更新的节点
    UPDATE article_comments 
    SET root_parent_id = id 
    WHERE root_parent_id IS NULL;
END ;;
DELIMITER ;
/*!50003 SET sql_mode              = @saved_sql_mode */ ;
/*!50003 SET character_set_client  = @saved_cs_client */ ;
/*!50003 SET character_set_results = @saved_cs_results */ ;
/*!50003 SET collation_connection  = @saved_col_connection */ ;
/*!50003 DROP PROCEDURE IF EXISTS `UpdateCommentRootIds` */;
/*!50003 SET @saved_cs_client      = @@character_set_client */ ;
/*!50003 SET @saved_cs_results     = @@character_set_results */ ;
/*!50003 SET @saved_col_connection = @@collation_connection */ ;
/*!50003 SET character_set_client  = utf8mb4 */ ;
/*!50003 SET character_set_results = utf8mb4 */ ;
/*!50003 SET collation_connection  = utf8mb4_0900_ai_ci */ ;
/*!50003 SET @saved_sql_mode       = @@sql_mode */ ;
/*!50003 SET sql_mode              = 'ONLY_FULL_GROUP_BY,STRICT_TRANS_TABLES,NO_ZERO_IN_DATE,NO_ZERO_DATE,ERROR_FOR_DIVISION_BY_ZERO,NO_ENGINE_SUBSTITUTION' */ ;
DELIMITER ;;
CREATE DEFINER=`root`@`%` PROCEDURE `UpdateCommentRootIds`()
BEGIN
    DECLARE done INT DEFAULT FALSE;
    DECLARE current_id INT;
    DECLARE current_root INT;
    DECLARE cur CURSOR FOR 
        SELECT id, root_parent_id FROM article_comments 
        WHERE root_parent_id IS NOT NULL;
    DECLARE CONTINUE HANDLER FOR NOT FOUND SET done = TRUE;

    OPEN cur;
    read_loop: LOOP
        FETCH cur INTO current_id, current_root;
        IF done THEN
            LEAVE read_loop;
        END IF;
        
        -- 更新直接子节点
        UPDATE article_comments child
        JOIN article_comments parent ON child.parent_id = parent.id
        SET child.root_parent_id = current_root
        WHERE parent.id = current_id
        AND child.root_parent_id IS NULL;
    END LOOP;
    CLOSE cur;
END ;;
DELIMITER ;
/*!50003 SET sql_mode              = @saved_sql_mode */ ;
/*!50003 SET character_set_client  = @saved_cs_client */ ;
/*!50003 SET character_set_results = @saved_cs_results */ ;
/*!50003 SET collation_connection  = @saved_col_connection */ ;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed

CREATE TABLE IF NOT EXISTS blog_image_usage (
  kind CHAR(1) CHARACTER SET ascii NOT NULL COMMENT '文章、评论正文或头像',
  source_id INT NOT NULL COMMENT '来源记录',
  object_key VARCHAR(750) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL COMMENT '图片对象名，空值标识已索引来源',
  PRIMARY KEY (kind,source_id,object_key), INDEX idx_blog_image_key (object_key)
) ENGINE=InnoDB ROW_FORMAT=DYNAMIC DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS blog_admin_ip_guard (
    ip VARCHAR(45) NOT NULL PRIMARY KEY,
    failures INT NOT NULL DEFAULT 0,
    failure_at BIGINT NOT NULL DEFAULT 0,
    login_until BIGINT NOT NULL DEFAULT 0,
    traffic_until BIGINT NOT NULL DEFAULT 0
) ENGINE=InnoDB DEFAULT CHARSET=ascii;
-- 博客库：文章助手先保存任务，再后台生成并保存结果；不因页面离开或生成耗时而结束任务。
CREATE TABLE IF NOT EXISTS article_ai_task (
    task_id CHAR(32) NOT NULL COMMENT '客户端幂等任务号',
    owner_key CHAR(64) NOT NULL COMMENT '浏览器身份摘要',
    article_id INT NOT NULL COMMENT '文章编号',
    client_ip VARCHAR(45) NOT NULL COMMENT '提交时的来源地址，用于额度校验',
    request_json MEDIUMTEXT NULL COMMENT '问题与有限历史，不含供应商凭据',
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/RUNNING/DONE/FAILED',
    result_json MEDIUMTEXT NULL COMMENT '已完成回答或明确错误',
    created_at DATETIME NOT NULL COMMENT '提交时间',
    updated_at DATETIME NOT NULL COMMENT '更新时间',
    PRIMARY KEY (task_id),
    KEY idx_article_ai_task_pending (status, created_at),
    KEY idx_article_ai_task_owner (owner_key, article_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='文章助手后台生成任务';
