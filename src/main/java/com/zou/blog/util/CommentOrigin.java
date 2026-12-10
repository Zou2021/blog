package com.zou.blog.util;

/** Server-only origin prefixes persist through the existing IP/audit-state codec. */
public final class CommentOrigin {
    /**
     * 保留头像：存量评论没有 owner:/ai: 前缀，博主与博主夫人的身份一直只靠这两个
     * 站点自有头像标记，读取时用它给存量数据兜底。
     */
    public static final String OWNER_AVATAR = "/images/avatar-default.svg?role=owner";
    public static final String SPOUSE_AVATAR = "/images/avatar-default.svg?role=spouse";

    /**
     * 博主与博主夫人的固定 QQ 号。提交评论时按 QQ 把头像固定成上面两张，
     * 于是身份只落在 avatar 这一列上：读取时一次字符串比较即可判定，
     * 不必为了认人多查 email 列，也不必在渲染时做额外查询。
     */
    public static final String OWNER_QQ = System.getenv("BLOG_OWNER_QQ");
    public static final String SPOUSE_QQ = System.getenv("BLOG_SPOUSE_QQ");

    /**
     * 博主夫人在评论区统一显示的昵称。前端填 QQ 后会按 QQ 资料自动带出昵称（她的 QQ 昵称不是这个），
     * 所以在入库前按 QQ 改写，库里存的就是这个名字；读取端不做任何替换。
     */
    public static final String SPOUSE_NICKNAME = "站点成员";

    public static final String ROLE_OWNER = "owner";
    public static final String ROLE_SPOUSE = "spouse";
    public static final String ROLE_AI = "ai";
    public static final String ROLE_GUEST = "guest";

    private CommentOrigin() { }

    public static String owner(String ip) { return "owner:" + ip; }
    public static String ai(String ip) { return "ai:" + ip; }
    public static String guest(String ip) { return "guest:" + ip; }
    public static boolean isOwner(String ip) { return ip != null && ip.startsWith("owner:"); }
    public static boolean isAi(String ip) { return ip != null && ip.startsWith("ai:"); }
    public static boolean isGuest(String ip) { return ip != null && ip.startsWith("guest:"); }
    public static String role(String ip) {
        return isOwner(ip) ? ROLE_OWNER : isAi(ip) ? ROLE_AI : ROLE_GUEST;
    }

    /**
     * 身份判定，每条评论渲染一次，走的都是 O(1) 的字符串比较。
     *
     * <p>先认服务端写入的来源前缀（登录博主与 AI 回复），再看保留头像。头像在提交时
     * 已按 QQ 固定，冒名提交则被打上 guest: 前缀，所以这里不需要再查任何字段。</p>
     */
    public static String role(String ip, String avatar) {
        if (ip != null) {
            if (isOwner(ip)) {
                return ROLE_OWNER;
            }
            if (isAi(ip)) {
                return ROLE_AI;
            }
            if (isGuest(ip)) {
                return ROLE_GUEST;
            }
        }
        if (isOwnerAvatar(avatar)) {
            return ROLE_OWNER;
        }
        if (isSpouseAvatar(avatar)) {
            return ROLE_SPOUSE;
        }
        return ROLE_GUEST;
    }

    /** 提交时按 QQ 固定头像；不是这两个 QQ 就返回 null，用访客自己的头像。 */
    public static String avatarForQq(String qq) {
        if (qq == null) {
            return null;
        }
        String trimmed = qq.trim();
        if (OWNER_QQ != null && OWNER_QQ.equals(trimmed)) {
            return OWNER_AVATAR;
        }
        if (SPOUSE_QQ != null && SPOUSE_QQ.equals(trimmed)) {
            return SPOUSE_AVATAR;
        }
        return null;
    }

    /** 提交时按 QQ 固定昵称：只有博主夫人的 QQ 会改写，其余返回 null（用表单里填的昵称）。 */
    public static String nicknameForQq(String qq) {
        return qq != null && SPOUSE_QQ != null && SPOUSE_QQ.equals(qq.trim()) ? SPOUSE_NICKNAME : null;
    }

    public static boolean isOwnerAvatar(String avatar) {
        return OWNER_AVATAR.equals(avatar);
    }

    public static boolean isSpouseAvatar(String avatar) {
        return SPOUSE_AVATAR.equals(avatar);
    }

    /** 保留头像只能由服务端按 QQ 写入，访客直接贴上来的一律视为冒用。 */
    public static boolean isReservedAvatar(String avatar) {
        return isOwnerAvatar(avatar) || isSpouseAvatar(avatar);
    }

}
