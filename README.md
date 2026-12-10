# 召田最帅boy博客

可独立部署的 Java 博客，基于 Spring Boot、Thymeleaf、MyBatis、MySQL 和 Caffeine。前台支持文章、标签、分类、归档、搜索、友链申请、评论和留言弹幕，后台可管理文章、评论审核、菜单、主题及站点设置。

**在线体验** [hqxiaozou.top](https://hqxiaozou.top/)

召田最帅boy的个人站点，记录 Java 技术笔记、系统实践和生活随记。

## 界面截图

### 公开前台

![召田最帅boy博客首页](docs/screenshots/home.jpg)

| 文章列表 | 文章归档 |
| --- | --- |
| [![文章列表](docs/screenshots/article-list.jpg)](docs/screenshots/article-list.jpg) | [![文章归档](docs/screenshots/archives.jpg)](docs/screenshots/archives.jpg) |

| 文章详情 | 留言板 |
| --- | --- |
| [![文章详情](docs/screenshots/article.jpg)](docs/screenshots/article.jpg) | [![留言板](docs/screenshots/guestbook.jpg)](docs/screenshots/guestbook.jpg) |

[![友情链接](docs/screenshots/friends.jpg)](docs/screenshots/friends.jpg)

### 管理后台

以下截图使用当前版本的本地演示数据。

<details>
<summary>查看工作台、文章、分类、标签、评论和菜单管理</summary>

[![管理工作台](docs/screenshots/admin.jpg)](docs/screenshots/admin.jpg)

| 文章管理 | 文章编辑 |
| --- | --- |
| [![文章管理](docs/screenshots/admin-articles.jpg)](docs/screenshots/admin-articles.jpg) | [![文章编辑](docs/screenshots/admin-editor.jpg)](docs/screenshots/admin-editor.jpg) |

| 分类目录 | 标签管理 |
| --- | --- |
| [![分类目录](docs/screenshots/admin-categories.jpg)](docs/screenshots/admin-categories.jpg) | [![标签管理](docs/screenshots/admin-tags.jpg)](docs/screenshots/admin-tags.jpg) |

| 评论管理 | 菜单管理 |
| --- | --- |
| [![评论管理](docs/screenshots/admin-comments.jpg)](docs/screenshots/admin-comments.jpg) | [![菜单管理](docs/screenshots/admin-menus.jpg)](docs/screenshots/admin-menus.jpg) |

</details>

## 本地运行

需要 JDK 8、Maven 3.9、MySQL 8.0 或 8.4，以及 Redis。管理后台的访问防护依赖 Redis，Redis 不可用时后台返回 503。

1. 克隆并进入项目。

   ```sh
   git clone https://github.com/Zou2021/blog.git
   cd blog
   ```

2. 用 MySQL 管理账号创建一个空数据库，导入初始化表结构，并给应用准备自己的数据库账号。初始化脚本会重建同名表，请只对空库执行。

   ```sh
   mysql -u root -p -e 'CREATE DATABASE myblog CHARACTER SET utf8mb4;'
   mysql -u root -p myblog < myblog.sql
   ```

3. 启动 Redis，设置数据库连接，打包并启动。将示例账号换成自己的账号，通过环境变量或部署平台注入数据库密码。

   ```sh
   export BLOG_DB_URL='jdbc:mysql://127.0.0.1:3306/myblog?serverTimezone=Asia/Shanghai'
   export BLOG_DB_USER='myblog_app'
   export BLOG_SESSION_COOKIE_SECURE=false
   export BLOG_REDIS_HOST=127.0.0.1
   export BLOG_REDIS_PORT=6379
   mvn clean package -DskipTests
   java -jar target/blog.jar --spring.config.name=blog
   ```

4. 打开 [首次安装](http://localhost:8091/install)，填写博客名称、网址、管理员邮箱、用户名和密码。安装完成后访问 [博客首页](http://localhost:8091/) 和 [管理后台](http://localhost:8091/admin)。请在对外开放服务前完成首次安装。

项目包含 AI 功能所需的共享 Java 源码，可从本仓库直接构建。应用默认监听 127.0.0.1:8091。换端口可设置 BLOG_PORT，经反向代理对外服务时，配置正确的站点地址、BLOG_PUBLIC_ORIGINS（逗号分隔的精确来源）和 BLOG_SESSION_COOKIE_SECURE。

## 配置

配置入口为 [blog.yml](src/main/resources/blog.yml) 和 [AI 配置](src/main/resources/official-ai-defaults.properties)。密码、密钥和令牌由本机环境或部署系统注入。

| 功能 | 主要变量 |
| --- | --- |
| 数据库 | BLOG_DB_URL、BLOG_DB_USER、BLOG_DB_PASSWORD |
| Redis | BLOG_REDIS_HOST、BLOG_REDIS_PORT、BLOG_REDIS_PASSWORD |
| 邮件 | BLOG_MAIL_HOST、BLOG_MAIL_PORT、BLOG_MAIL_USERNAME、BLOG_MAIL_PASSWORD、BLOG_MAIL_SSL。发件人使用 SMTP 账号，站长通知使用安装时填写的邮箱。 |
| 七牛封面和图片 | QINIU_ACCESS_KEY、QINIU_SECRET_KEY、BLOG_QINIU_COVER_BUCKET、BLOG_QINIU_COVER_DOMAIN，以及可选的 BLOG_QINIU_IMAGE_BUCKET、BLOG_QINIU_IMAGE_DOMAIN、BLOG_QINIU_DELETE_CODE_EMAIL。 |
| 文章助手 | BLOG_ARTICLE_AI_ENABLED、CHATANYWHERE_API_URL、CHATANYWHERE_PRIMARY_API_KEY，可选 CHATANYWHERE_FALLBACK_API_KEY。 |
| AI 评论审核和回复 | BLOG_COMMENT_AI_AUDIT_ENABLED、BLOG_COMMENT_AI_REPLY_ENABLED、ZHI_API_URL、ZHI_API_KEY。使用 OpenAI 或其他兼容服务时，按 AI 配置填写对应凭据和实际可用的模型。 |
| 天气、地图与 IP 归属地 | SENIVERSE_API_KEY、GAODE_API_KEY、IPAPI_ID、IPAPI_KEY、IPAPI_URL。按需启用。 |
| 小程序后台 | 可选，需另行运行兼容服务，并设置 RECIPE_ADMIN_BASE_URL 和 RECIPE_ADMIN_TOKEN。 |

AI 功能默认关闭。全新实例会在首次安装时创建示例文章和管理员。`db/manual/` 是旧库升级脚本目录，全新实例只需导入 `myblog.sql`。
