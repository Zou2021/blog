package com.zou.blog.convert;

import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.domain.User;
import com.zou.blog.model.dto.MaydayConst;
import com.zou.blog.model.dto.IpLocationResult;
import com.zou.blog.util.IpParseUtil;
import com.zou.blog.util.CommentEmail;
import com.zou.blog.util.CommentOrigin;
import com.zou.blog.web.interceptor.CsrfInterceptor;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.mapstruct.Mapper;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;
import java.util.Date;

/**
 * 评论信息转换器
 * 支持县级行政区划定位
 *
 * @author: 邹祥发
 * @date: 2022/9/8 13:46
 */
@Mapper(componentModel = "spring")
public interface CommentInfoConverter {
    default Comments map(HttpServletRequest request) throws Exception {
        String ip = IpParseUtil.getIpAddr(request);

        Comments comments = new Comments();
        // 内容由服务层统一进行实体规范化与XSS转义，避免重复编码
        String rawContent = request.getParameter("content");
        comments.setContent(rawContent != null ? rawContent : "");
        comments.setEmail(CommentEmail.normalize(request.getParameter("email")));
        comments.setCreateTime(new Date());
        comments.setBlogId(Integer.valueOf(request.getParameter("blogid")));
        comments.setBlogUrl(request.getParameter("blogUrl"));

        comments.setIp(ip);
        comments.setUpdateTime(new Date());
        int parentId = Integer.parseInt(request.getParameter("parentId"));

        // 数值越大则优先展示
        if (parentId == -1) {
            comments.setSort(1);
        } else {
            comments.setSort(Integer.parseInt(String.valueOf(System.currentTimeMillis() / 990)));
        }

        // is_visible由CommentServiceImpl统一设置，这里不设置
        // 设置父节点id，-1为首节点
        comments.setParentId(parentId);
        comments.setParentName(request.getParameter("parentName"));

        HttpSession session = request.getSession(false);
        Object identity = session == null ? null : session.getAttribute(MaydayConst.USER_SESSION_KEY);
        // 登录着后台、表单里却明确填了别人的 QQ（例如博主在同一个浏览器里试访客留言），
        // 就按那位访客记，不能因为会话里有博主就把留言改成博主的。只会降权，不会提权。
        String formQq = CommentEmail.normalizeQq(request.getParameter("qq"));
        boolean postingAsAnotherVisitor = formQq != null && !formQq.isEmpty()
                && !CommentOrigin.OWNER_QQ.equals(formQq);
        if (identity instanceof User && ((User) identity).getUserId() != null && !postingAsAnotherVisitor) {
            String token = (String) session.getAttribute(CsrfInterceptor.TOKEN_SESSION_KEY);
            String supplied = request.getHeader(CsrfInterceptor.TOKEN_HEADER);
            if (supplied == null) supplied = request.getParameter(CsrfInterceptor.TOKEN_PARAM);
            if (token == null || !token.equals(supplied)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "CSRF token invalid");
            }
            User owner = (User) identity;
            String name = owner.getUserDisplayName() == null ? owner.getUserName() : owner.getUserDisplayName();
            comments.setNickname(storedNickname(name, "博主"));
            // 用站点固定的博主头像，与按博主 QQ 留言、存量博主留言保持一致；
            // 后台账号头像（user_portrait）是另一张图，放进评论区会显得像别人
            comments.setAvatar(CommentOrigin.OWNER_AVATAR);
            comments.setEmail(owner.getUserEmail());
            comments.setIp(CommentOrigin.owner(ip));
        } else {
            String rawNickname = request.getParameter("nickname");
            String qq = submittedQq(request);
            // 博主夫人按 QQ 固定昵称（前端按 QQ 资料自动带出的昵称不是她在站里用的名字），入库前就改好
            String fixedNickname = CommentOrigin.nicknameForQq(qq);
            comments.setNickname(fixedNickname != null ? fixedNickname : storedNickname(rawNickname, "匿名用户"));
            // 博主与博主夫人按 QQ 固定头像，身份就此落在 avatar 列上，
            // 读取时一次字符串比较就能出标签，不必再查别的字段。
            String fixedAvatar = CommentOrigin.avatarForQq(qq);
            if (fixedAvatar != null) {
                comments.setAvatar(fixedAvatar);
            } else {
                String submittedAvatar = request.getParameter("avatar");
                comments.setAvatar(submittedAvatar);
                if (CommentOrigin.isReservedAvatar(submittedAvatar)) {
                    // 保留头像只该由上面那段按 QQ 写入。直接贴上来的记成访客来源，
                    // 免得绕开 QQ 校验白拿身份标签。
                    comments.setIp(CommentOrigin.guest(ip));
                }
            }
        }
        // Identity/CSRF and numeric fields have been checked before any outbound call.
        comments.setProvince(buildLocationString(IpParseUtil.parseByApi(ip)));
        return comments;
    }

    /**
     * 取本次提交的 QQ 号。
     *
     * <p>优先用表单的 qq 字段；邮箱框可以手工改，只在没带 qq 时（比如浏览器缓存了
     * 旧版页面）才退回从自动填好的 &lt;QQ&gt;@qq.com 里取。</p>
     */
    default String submittedQq(HttpServletRequest request) {
        String qq = CommentEmail.normalizeQq(request.getParameter("qq"));
        if (qq != null && !qq.isEmpty()) {
            return qq;
        }
        String email = request.getParameter("email");
        if (email == null) {
            return null;
        }
        int at = email.indexOf('@');
        return at > 0 ? email.substring(0, at) : null;
    }

    /**
     * 构建地理位置字符串
     * 使用接口盒子API返回的县级定位，失败时统一返回“IP未知”
     *
     * @param locationResult API定位结果
     * @return 地理位置字符串
     */
    default String buildLocationString(IpLocationResult locationResult) {
        if (locationResult != null && locationResult.getCode() == 200) {
            String fullLocation = locationResult.getFullLocation();
            if (fullLocation != null && !fullLocation.isEmpty()) {
                // 如果是国外IP，加上国家前缀
                if (!locationResult.isChinaIp()) {
                    return locationResult.getFullLocationWithCountry();
                }
                return fullLocation;
            }
        }
        return "IP未知";
    }

    /**
     * 昵称按原文入库，不做 HTML 转义。
     * <p>所有输出端都会自己转义：模板用 th:text、前端脚本用 escapeCommentHtml / textContent、邮件用
     * BlogEmailTemplateRenderer.escapeHtml。原来入库前还用 HtmlUtils.htmlEscape 转了一遍，它会把「•」「—」「’」
     * 这类普通字符也换成 &amp;bull; 等实体，结果页面上直接显示出「&amp;bull;」，组合字符还会挂到分号上变成方块。</p>
     */
    static String storedNickname(String raw, String fallback) {
        String value = raw == null ? "" : raw.trim();
        return value.isEmpty() ? fallback : value;
    }
}
