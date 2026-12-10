package com.zou.blog.util;

import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 表情图片工具类
 * 用于将自定义表情转换为Base64图片，支持AI多模态识别
 *
 * @author: AI Assistant
 * @date: 2026/03/20
 */
@Slf4j
public class EmojiImageUtils {

    // 表情图片缓存 (emojiName -> base64Data)
    private static final Map<String, String> emojiBase64Cache = new ConcurrentHashMap<>();

    // 表情文件扩展名
    private static final String EMOJI_EXTENSION = ".png";

    // 匹配 [:表情名:] 格式的正则表达式
    private static final Pattern EMOJI_PATTERN = Pattern.compile("\\[:([a-zA-Z0-9_@-]+):\\]");

    // 匹配 <img src=".../emoji/表情名.png" ...> 格式的正则表达式
    private static final Pattern EMOJI_IMG_PATTERN = Pattern.compile("<img[^>]+src=\"[^\"]*/emoji/([a-zA-Z0-9_@-]+)\\.png\"[^>]*>");

    // 表情描述映射，帮助AI理解表情含义
    private static final Map<String, String> EMOJI_DESCRIPTIONS = new HashMap<>();

    static {
        initEmojiDescriptions();
    }

    /**
     * 初始化表情描述映射
     */
    private static void initEmojiDescriptions() {
        // 描述来自逐张视觉核对，统一包含客观画面和常见聊天语气。
        EMOJI_DESCRIPTIONS.put("10025", "画面：长发卡通人物咧嘴笑，旁写‘那我走???’；语气：疑惑地告辞、尴尬离场或反问。");
        EMOJI_DESCRIPTIONS.put("27@3x", "画面：泪汪汪的脸用双手捂住嘴；语气：感动、惊喜、受宠若惊或强忍情绪。");
        EMOJI_DESCRIPTIONS.put("86@3x", "画面：额头冒汗却露出整排牙齿大笑；语气：紧张、尴尬、心虚或强颜欢笑。");
        EMOJI_DESCRIPTIONS.put("a", "画面：红色圆形按钮上写白色‘啊’字；语气：突然惊讶、感叹或大声回应。");
        EMOJI_DESCRIPTIONS.put("aa", "画面：黄脸瞪眼并张大嘴，神情惊恐；语气：震惊、害怕、猝不及防。");
        EMOJI_DESCRIPTIONS.put("aixin", "画面：一颗完整的红色爱心；语气：喜欢、爱意、感谢或支持。");
        EMOJI_DESCRIPTIONS.put("aixin01", "画面：双手弯曲手指组成心形；语气：比心、表达喜欢、感谢或祝福。");
        EMOJI_DESCRIPTIONS.put("baoquan", "画面：双手在胸前抱拳拱手；语气：致谢、拜托、佩服或礼貌致意。");
        EMOJI_DESCRIPTIONS.put("biaomianweixiao", "画面：前方笑脸遮着后方愤怒红脸；语气：表面微笑、内心生气或忍住不发作。");
        EMOJI_DESCRIPTIONS.put("biaomianziya", "画面：前方龇牙笑脸遮着后方白眼脸；语气：强颜欢笑、表面配合但内心嫌弃。");
        EMOJI_DESCRIPTIONS.put("bishi", "画面：小黄人抱臂、眯眼并撇嘴；语气：鄙视、嫌弃、不服或看不上。");
        EMOJI_DESCRIPTIONS.put("bixin", "画面：手指比出小爱心，指尖上方有红心；语气：喜爱、支持、感谢或友好示意。");
        EMOJI_DESCRIPTIONS.put("bugaoxing", "画面：黄脸半眯眼、眉头下压并撇嘴；语气：不高兴、不满、闹情绪或轻微生气。");
        EMOJI_DESCRIPTIONS.put("bukan", "画面：双手捂脸但从指缝偷看；语气：害羞、不敢看、尴尬又好奇。");
        EMOJI_DESCRIPTIONS.put("bulls@3x", "画面：一头侧身站立的棕色公牛；语气：力量、冲劲、倔强，也可借‘牛’表示厉害。");
        EMOJI_DESCRIPTIONS.put("buxixi", "画面：笑脸抬起一根手指作提醒；语气：先别笑、由玩笑转认真、提醒或制止。");
        EMOJI_DESCRIPTIONS.put("cake", "画面：插着三根蜡烛的巧克力生日蛋糕；语气：生日祝福、庆祝或分享甜点。");
        EMOJI_DESCRIPTIONS.put("cheers", "画面：两只装有浅色饮品的高脚杯相碰；语气：干杯、庆祝、祝贺或友好致意。");
        EMOJI_DESCRIPTIONS.put("chenqiangluolei", "画面：戴像素墨镜的笑脸两侧流下蓝色眼泪；语气：逞强落泪、笑中带泪或假装没事。");
        EMOJI_DESCRIPTIONS.put("chouchang", "画面：含泪的黄脸皱眉、鼻子发红并勉强微笑；语气：惆怅、委屈、难过或欲哭无泪。");
        EMOJI_DESCRIPTIONS.put("comeon", "画面：一只手弯曲食指作勾手动作；语气：叫对方过来、邀请，也可能带挑衅意味。");
        EMOJI_DESCRIPTIONS.put("dacall", "画面：蓝色猫形角色闭眼呐喊并挥舞两根荧光棒；语气：热烈支持、打气、应援或欢呼。");
        EMOJI_DESCRIPTIONS.put("damuzhi", "画面：一只手竖起大拇指；语气：点赞、认可、赞同或夸奖。");
        EMOJI_DESCRIPTIONS.put("daxiao", "画面：黄脸闭眼并张大嘴放声大笑；语气：非常开心、爆笑或觉得好玩。");
        EMOJI_DESCRIPTIONS.put("diao", "画面：一枝低垂、花瓣褪色的枯萎玫瑰；语气：失落、凋零、遗憾或关系结束。");
        EMOJI_DESCRIPTIONS.put("dui", "画面：橙色圆形按钮上写白色‘对’字；语气：确认正确、同意或赞成。");
        EMOJI_DESCRIPTIONS.put("duzui", "画面：黄脸抱臂、抬眼并嘟嘴作亲吻状；语气：撒娇、索吻、赌气或轻微不满。");
        EMOJI_DESCRIPTIONS.put("erha", "画面：哈士奇眯眼坏笑，嘴里叼着玫瑰；语气：傻萌、搞怪、油腻示爱或逗趣。");
        EMOJI_DESCRIPTIONS.put("fafa", "画面：白色麻将牌上写红色‘發’字；语气：祝发财、求好运或节日吉祥。");
        EMOJI_DESCRIPTIONS.put("feiji", "画面：一架向右上方飞行的黄色纸飞机；语气：发送、出发、远行或消息飞走。");
        EMOJI_DESCRIPTIONS.put("fu", "画面：红色菱形挂饰上写金色‘福’字；语气：祝福、吉祥、过年或好运。");
        EMOJI_DESCRIPTIONS.put("ganfan", "画面：卡通脸端着红碗、拿筷子大口吃饭；语气：开饭、很饿、享受美食或积极干饭。");
        EMOJI_DESCRIPTIONS.put("gangaliuhan", "画面：黄脸斜眼勉强笑，脸侧有一大滴汗；语气：尴尬、心虚、无奈或不知道怎么接话。");
        EMOJI_DESCRIPTIONS.put("garbage", "画面：扎口黑色垃圾袋长着一双圆眼睛；语气：垃圾、该丢掉、嫌弃，也可用于自嘲很差。");
        EMOJI_DESCRIPTIONS.put("goutou", "画面：睁大眼睛、微微带笑的柴犬狗头；语气：调侃、反讽、开玩笑或降低话语严肃度。");
        EMOJI_DESCRIPTIONS.put("guai", "画面：小黄脸脸红、泪汪汪地温顺微笑；语气：乖巧、卖萌、听话或希望被温柔对待。");
        EMOJI_DESCRIPTIONS.put("guanzhuwo", "画面：眨眼笑脸举着写有‘关注我’的红牌；语气：请求关注、求支持或主动互动。");
        EMOJI_DESCRIPTIONS.put("guzhang", "画面：两只手正在拍掌，周围有动作线；语气：鼓掌、赞赏、欢迎或祝贺。");
        EMOJI_DESCRIPTIONS.put("han", "画面：半眯眼的黄脸神情平淡，额角挂着汗滴；语气：无语、尴尬、无奈或略感压力。");
        EMOJI_DESCRIPTIONS.put("hehe", "画面：圆黄脸眯眼、脸颊泛红并保持微笑；语气：礼貌微笑、呵呵、不置可否，也可能略显敷衍。");
        EMOJI_DESCRIPTIONS.put("heilian", "画面：深黑色圆脸睁大眼睛并露出意味深长的微笑；语气：黑化式淡定、微妙、诡异或看破不说破。");
        EMOJI_DESCRIPTIONS.put("heixian", "画面：黄脸勉强笑，额角冒汗并出现蓝色压力黑线；语气：尴尬、无语、头疼或被难住。");
        EMOJI_DESCRIPTIONS.put("horse@3x", "画面：一匹棕色马的侧面头像；语气：与马、奔跑或赶路相关，也可作动物梗。");
        EMOJI_DESCRIPTIONS.put("hot", "画面：橙红黄脸翻白眼、张嘴喘气，头顶冒火；语气：太热、上火、烦躁或被气到发烫。");
        EMOJI_DESCRIPTIONS.put("huaji", "画面：黄脸眯眼、脸颊泛红并露出得意笑容；语气：滑稽、偷乐、调皮或略带幸灾乐祸。");
        EMOJI_DESCRIPTIONS.put("huanglianganbei", "画面：斜眼微笑的黄脸举起一杯红酒；语气：敬酒、干杯、庆祝或轻松致意。");
        EMOJI_DESCRIPTIONS.put("huanglianqidao", "画面：泪汪汪的黄脸双手合十；语气：祈祷、拜托、请求帮助或真诚期待。");
        EMOJI_DESCRIPTIONS.put("huaxin", "画面：黄脸双眼和周围都冒出红心，嘴呈亲吻状；语气：心动、迷恋、喜欢或看到美好事物。");
        EMOJI_DESCRIPTIONS.put("hufen", "画面：泪汪汪的笑脸举着写有‘互粉’的红牌；语气：请求互相关注、互相支持或社交互动。");
        EMOJI_DESCRIPTIONS.put("hug", "画面：两个人闭眼微笑并相互拥抱；语气：安慰、亲近、感谢、欢迎或给予温暖。");
        EMOJI_DESCRIPTIONS.put("image_emoticon136@2x", "画面：白色小鼠闭眼微笑，露出粉色耳朵和胡须；语气：温柔、可爱、乖巧或友好。");
        EMOJI_DESCRIPTIONS.put("image_emoticon137@2x", "画面：白色小鼠抱着红心，眼睛亮晶晶；语气：喜欢、送爱心、可爱示好或感谢。");
        EMOJI_DESCRIPTIONS.put("image_emoticon24@2x", "画面：小黄脸闭眼微笑，双手托着脸颊；语气：开心、陶醉、可爱或被暖到。");
        EMOJI_DESCRIPTIONS.put("image_emoticon26@2x", "画面：小黄脸眯眼并露出整排牙齿笑；语气：开心、得意、调皮或憋不住笑。");
        EMOJI_DESCRIPTIONS.put("image_emoticon45@2x", "画面：两个蓝色八分音符；语气：音乐、唱歌、听歌或心情轻快。");
        EMOJI_DESCRIPTIONS.put("image_emoticon72@2x", "画面：小黄脸闭眼大笑，两侧流出眼泪；语气：笑哭、爆笑或觉得特别好笑。");
        EMOJI_DESCRIPTIONS.put("image_emoticon85@2x", "画面：神情低落的小黄脸从墙后探出半张脸；语气：小心观察、害羞、委屈或不敢完全露面。");
        EMOJI_DESCRIPTIONS.put("image_emoticon88@2x", "画面：小黄脸睁大眼睛、脸颊通红并双手捧脸；语气：惊讶、害羞、受宠若惊或难以置信。");
        EMOJI_DESCRIPTIONS.put("image_emoticon95@2x", "画面：戴着小皇冠的黄脸张嘴大笑；语气：特别开心、得意、庆祝或高光时刻。");
        EMOJI_DESCRIPTIONS.put("jiaolv", "画面：拟人绿色瓜果瞪大眼睛、紧张地咬着手；语气：焦虑、担心、坐立不安或压力很大。");
        EMOJI_DESCRIPTIONS.put("jiayou", "画面：双手托着写有‘加油’的红色爱心；语气：鼓励、支持、打气或祝对方坚持住。");
        EMOJI_DESCRIPTIONS.put("jingku", "画面：黄脸瞪大眼睛、张大嘴并流泪；语气：震惊到哭、被吓到或情绪冲击强烈。");
        EMOJI_DESCRIPTIONS.put("jingxi", "画面：黄脸双眼变成闪亮星星，张嘴大笑；语气：惊喜、期待、崇拜或看到心仪事物。");
        EMOJI_DESCRIPTIONS.put("jinli", "画面：一条橙红色锦鲤向左游动；语气：好运、转运、祝福或许愿成功。");
        EMOJI_DESCRIPTIONS.put("jirou", "画面：一条弯曲并绷紧肌肉的手臂；语气：力量、强壮、努力、加油或能做到。");
        EMOJI_DESCRIPTIONS.put("jitui", "画面：一只烤熟的棕色鸡腿；语气：美食、开吃、奖励或表达馋了。");
        EMOJI_DESCRIPTIONS.put("kiss", "画面：闭眼黄脸噘嘴吹出一颗红心；语气：飞吻、亲昵、喜爱或感谢。");
        EMOJI_DESCRIPTIONS.put("kisskiss", "画面：眯眼黄脸噘嘴并用手遮在嘴前；语气：亲亲、飞吻、撒娇或亲密示好。");
        EMOJI_DESCRIPTIONS.put("koubi", "画面：黄脸歪眼并用手指抠鼻；语气：不屑、不在乎、无聊或故意搞怪。");
        EMOJI_DESCRIPTIONS.put("ku", "画面：黄脸戴黑色墨镜并自信微笑；语气：酷、帅气、自信或淡定。");
        EMOJI_DESCRIPTIONS.put("kuanghan", "画面：黄脸闭眼张嘴，脸上同时流下多滴大汗；语气：压力爆表、极度尴尬、无语或慌张。");
        EMOJI_DESCRIPTIONS.put("kun", "画面：小黄脸闭眼侧睡，头顶有‘Zzz’；语气：困倦、疲惫、睡觉或晚安。");
        EMOJI_DESCRIPTIONS.put("kuse", "画面：戴方框眼镜般大眼的笑脸泪流满面；语气：苦笑、笑中带泪、无奈或苦中作乐。");
        EMOJI_DESCRIPTIONS.put("laugh", "画面：黄脸用手捂住额头并笑到流泪；语气：笑哭、被逗到、哭笑不得或离谱得好笑。");
        EMOJI_DESCRIPTIONS.put("lei", "画面：黄脸闭眼张嘴嚎哭，眼泪从两侧喷出；语气：大哭、伤心、委屈，也可能是感动落泪。");
        EMOJI_DESCRIPTIONS.put("lihua", "画面：彩色纸屑从派对礼花筒中喷出；语气：庆祝、恭喜、开幕或制造欢乐气氛。");
        EMOJI_DESCRIPTIONS.put("meigui", "画面：一朵带绿色茎叶的红玫瑰；语气：浪漫、赞美、感谢、示爱或献花。");
        EMOJI_DESCRIPTIONS.put("meng", "画面：橙黄脸抬眼发呆、嘴唇微张，神情空白；语气：懵、没反应过来、困惑或走神。");
        EMOJI_DESCRIPTIONS.put("miantian", "画面：黄脸脸颊泛红、眼睛向上看并微张嘴；语气：腼腆、害羞、不好意思或欲言又止。");
        EMOJI_DESCRIPTIONS.put("nidongde", "画面：黄脸眯眼并露出整排牙齿坏笑；语气：你懂的、心照不宣、默契或暗示。");
        EMOJI_DESCRIPTIONS.put("niguolaia", "画面：一只手弯曲食指反复作勾手动作；语气：你过来、邀请靠近，也可能是挑衅。");
        EMOJI_DESCRIPTIONS.put("niu", "画面：棕色卡通牛头泪汪汪、嘴角下垂；语气：可怜卖萌，也可借‘牛’表达厉害或佩服。");
        EMOJI_DESCRIPTIONS.put("nu", "画面：红脸竖眉、咬牙，头顶有愤怒符号；语气：生气、暴怒、不满或忍无可忍。");
        EMOJI_DESCRIPTIONS.put("ok", "画面：一只手用拇指和食指围成圆圈；语气：OK、同意、确认、没问题或完成。");
        EMOJI_DESCRIPTIONS.put("pingguo", "画面：一只带绿叶的红苹果；语气：水果、健康，也可取‘苹’音表达平安祝福。");
        EMOJI_DESCRIPTIONS.put("qiaoda", "画面：锤子正敲在闭眼黄脸头顶并产生冲击光；语气：敲打、提醒、催促或玩笑式教训。");
        EMOJI_DESCRIPTIONS.put("qiqiu", "画面：一个带星光纹理的粉红气球；语气：庆祝、生日、欢乐或营造轻快气氛。");
        EMOJI_DESCRIPTIONS.put("qiuqiule", "画面：星星眼黄脸双手合十，周围冒出爱心；语气：求求了、拜托、恳求或热切期待。");
        EMOJI_DESCRIPTIONS.put("rangwokankan", "画面：大眼黄脸抬手搭在额前向远处看；语气：让我看看、好奇围观、寻找或关注进展。");
        EMOJI_DESCRIPTIONS.put("refuse", "画面：黄脸闭眼皱眉，双臂交叉成拒绝姿势；语气：不要、不同意、拒绝或坚决制止。");
        EMOJI_DESCRIPTIONS.put("rencuo", "画面：卡通人物低头跪坐、双手放在腿前；语气：认错、道歉、服软或请求原谅。");
        EMOJI_DESCRIPTIONS.put("ruo", "画面：一只手竖起向下的大拇指；语气：差评、不行、失败、否定或自谦较弱。");
        EMOJI_DESCRIPTIONS.put("shamate", "画面：戴墨镜的脸留着夸张亮蓝长发；语气：杀马特风、搞怪、非主流或夸张耍酷。");
        EMOJI_DESCRIPTIONS.put("shengli", "画面：一只手伸出食指和中指比V；语气：胜利、成功、拍照、开心或和平。");
        EMOJI_DESCRIPTIONS.put("shengqi", "画面：一个醒目的红色四叉愤怒符号；语气：生气、恼火、强烈不满或警告。");
        EMOJI_DESCRIPTIONS.put("shi", "画面：一坨橙色便便长着笑脸，周围有蓝色小点；语气：嫌弃、吐槽、恶搞或自嘲糟糕。");
        EMOJI_DESCRIPTIONS.put("shuanQ", "画面：流汗笑脸举着写有‘栓Q~’的红牌；语气：网络式‘谢谢’，常带无语、反讽或被整到的调侃。");
        EMOJI_DESCRIPTIONS.put("shy", "画面：黄脸闭眼、睫毛下垂并含蓄微笑；语气：害羞、腼腆、温柔或暗自开心。");
        EMOJI_DESCRIPTIONS.put("six", "画面：立体粉色数字‘666’；语气：夸赞厉害、操作精彩、佩服或认可。");
        EMOJI_DESCRIPTIONS.put("snow", "画面：一片浅蓝色六角雪花；语气：下雪、寒冷、冬天或清凉。");
        EMOJI_DESCRIPTIONS.put("songhua", "画面：眨眼笑脸嘴里横叼一枝红玫瑰；语气：送花、示爱、感谢、赞美或耍帅。");
        EMOJI_DESCRIPTIONS.put("songxin", "画面：泪汪汪的黄脸双手捧着一颗红心；语气：送爱心、真诚喜欢、关心、感谢或安慰。");
        EMOJI_DESCRIPTIONS.put("suanshuang", "画面：黄脸皱眉流汗、舌头歪伸，神情难受；语气：酸爽、刺激、难受又上头或滋味复杂。");
        EMOJI_DESCRIPTIONS.put("sun", "画面：带光芒的黄色太阳闭眼微笑；语气：阳光、温暖、好天气、积极或治愈。");
        EMOJI_DESCRIPTIONS.put("tangping", "画面：卡通人物四肢摊开仰面躺下；语气：躺平、累瘫、放弃挣扎、休息或佛系。");
        EMOJI_DESCRIPTIONS.put("tanqi", "画面：半眯眼黄脸低头吐出一口白气；语气：叹气、疲惫、无奈、失望或松一口气。");
        EMOJI_DESCRIPTIONS.put("tree", "画面：挂着彩球和金星的绿色圣诞树；语气：圣诞节、节日祝福、装饰或冬日氛围。");
        EMOJI_DESCRIPTIONS.put("waizui@3x", "画面：写实夸张脸歪嘴、挑眉并斜眼；语气：不屑、得意、挑衅或歪嘴战神式戏谑。");
        EMOJI_DESCRIPTIONS.put("wanan", "画面：深蓝月牙闭眼睡觉，旁边有黄色星星；语气：晚安、困了、结束聊天或祝好梦。");
        EMOJI_DESCRIPTIONS.put("weiqu", "画面：小黄脸皱眉噘嘴，双手攥在胸前；语气：委屈、难过、被欺负、忍耐或求安慰。");
        EMOJI_DESCRIPTIONS.put("wugan", "画面：灰色猫脸半睁眼、吐着舌头，神情呆滞；语气：无感、冷漠、放空、无所谓或懒得回应。");
        EMOJI_DESCRIPTIONS.put("wuyu", "画面：卡通人物弯腰低头、满头大汗并勉强笑；语气：无语、无奈、尴尬、服了或抱歉退让。");
        EMOJI_DESCRIPTIONS.put("wuzuixiao", "画面：脸颊泛红的黄脸用手捂嘴偷笑；语气：忍笑、害羞、窃喜或礼貌地笑。");
        EMOJI_DESCRIPTIONS.put("xiaochou@3x", "画面：彩虹爆炸头的小丑瞪眼，头旁有感叹号；语气：小丑竟是自己、自嘲、荒诞或震惊。");
        EMOJI_DESCRIPTIONS.put("xiaogou", "画面：小狗闭眼吐舌并开心咧嘴；语气：可爱、亲近、活泼、撒娇或开心。");
        EMOJI_DESCRIPTIONS.put("xigua", "画面：一块红瓤绿皮西瓜，带黑色瓜籽；语气：吃瓜围观、夏天、清凉或水果。");
        EMOJI_DESCRIPTIONS.put("xingxingyan", "画面：黄脸双眼变成星星并张嘴大笑；语气：崇拜、惊艳、期待、兴奋或非常喜欢。");
        EMOJI_DESCRIPTIONS.put("xinsui", "画面：一颗红心从中间裂成两半；语气：心碎、伤心、失望、被拒绝或关系破裂。");
        EMOJI_DESCRIPTIONS.put("xixi", "画面：黄脸眯眼并露出夸张整排白牙；语气：嘻嘻、开心、得意、调皮或有点欠揍地笑。");
        EMOJI_DESCRIPTIONS.put("ye", "画面：黄脸眨眼大笑，双手同时比V；语气：耶、胜利、成功、庆祝或活泼拍照。");
        EMOJI_DESCRIPTIONS.put("yitouluanma", "画面：面无表情的黄脸头顶缠着一团黑色乱线；语气：思绪混乱、看不懂、头大或信息过载。");
        EMOJI_DESCRIPTIONS.put("yiwen", "画面：黄脸睁大眼、微张嘴，头顶有红色问号；语气：疑问、不理解、困惑或请求解释。");
        EMOJI_DESCRIPTIONS.put("yuanbao", "画面：一个金黄色传统元宝；语气：财富、发财、好运、红包或新年祝福。");
        EMOJI_DESCRIPTIONS.put("yun", "画面：黄脸双眼呈螺旋状并张嘴发愣；语气：头晕、被绕晕、混乱、震惊或失去方向。");
        EMOJI_DESCRIPTIONS.put("zhaxin", "画面：一颗粉红爱心被蓝色尖针从侧面刺穿；语气：扎心、被戳中痛处、受伤或心痛。");
        EMOJI_DESCRIPTIONS.put("zhenbang", "画面：皱眉黄脸握紧拳头向前举起；语气：有力量、坚定、加油，也可表示真棒或认可。");
        EMOJI_DESCRIPTIONS.put("zongzi", "画面：用绿叶包裹并以细绳捆扎的粽子；语气：端午节、节日祝福、传统美食或想吃。");
        EMOJI_DESCRIPTIONS.put("zszj_blbl", "画面：黑白线稿猫脸瞪大眼睛，头旁有受惊线条；语气：突然震惊、愣住、困惑或尴尬发懵。");
    }

    /**
     * 将表情图片转换为Base64编码
     *
     * @param emojiName 表情名称（不含扩展名）
     * @return Base64编码的图片数据，如果失败返回null
     */
    public static String convertEmojiToBase64(String emojiName) {
        // 先检查缓存
        if (emojiBase64Cache.containsKey(emojiName)) {
            return emojiBase64Cache.get(emojiName);
        }

        try {
            // 从classpath读取表情图片
            String resourcePath = "static/img/emoji/" + emojiName + EMOJI_EXTENSION;
            ClassPathResource resource = new ClassPathResource(resourcePath);

            if (!resource.exists()) {
                log.warn("表情图片不存在: {}", resourcePath);
                return null;
            }

            // 读取图片并转换为Base64
            byte[] imageBytes;
            try (InputStream is = resource.getInputStream();
                 ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[1024];
                int len;
                while ((len = is.read(buffer)) != -1) {
                    baos.write(buffer, 0, len);
                }
                imageBytes = baos.toByteArray();
            }

            // 转换为Base64
            String base64Data = Base64.getEncoder().encodeToString(imageBytes);
            // 添加Data URI前缀
            String base64WithPrefix = "data:image/png;base64," + base64Data;

            // 缓存结果
            emojiBase64Cache.put(emojiName, base64WithPrefix);

            return base64WithPrefix;

        } catch (IOException e) {
            log.error("转换表情图片为Base64失败: {}", emojiName, e);
            return null;
        }
    }

    /**
     * 从内容中提取所有表情名称
     *
     * @param content 评论内容
     * @return 表情名称集合
     */
    public static Set<String> extractEmojisFromContent(String content) {
        Set<String> emojis = ConcurrentHashMap.newKeySet();

        if (content == null || content.isEmpty()) {
            return emojis;
        }

        // 匹配 [:表情名:] 格式
        Matcher matcher = EMOJI_PATTERN.matcher(content);
        while (matcher.find()) {
            emojis.add(matcher.group(1));
        }

        // 匹配 <img src=".../emoji/表情名.png" ...> 格式
        Matcher imgMatcher = EMOJI_IMG_PATTERN.matcher(content);
        while (imgMatcher.find()) {
            emojis.add(imgMatcher.group(1));
        }

        return emojis;
    }

    /**
     * 获取表情的文字描述
     *
     * @param emojiName 表情名称
     * @return 表情描述
     */
    public static String getEmojiDescription(String emojiName) {
        return EMOJI_DESCRIPTIONS.getOrDefault(emojiName, emojiName + "表情");
    }

    /**
     * 将内容中的表情标记替换为描述性文本
     *
     * @param content 原始内容
     * @return 替换后的内容
     */
    public static String replaceEmojisWithDescription(String content) {
        if (content == null || content.isEmpty()) {
            return content;
        }

        // 替换 [:表情名:] 格式
        Matcher matcher = EMOJI_PATTERN.matcher(content);
        StringBuffer sb = new StringBuffer();
        while (matcher.find()) {
            String emojiName = matcher.group(1);
            String description = getEmojiDescription(emojiName);
            matcher.appendReplacement(sb, "[" + description + "]");
        }
        matcher.appendTail(sb);

        // 替换 <img src=".../emoji/表情名.png" ...> 格式
        Matcher imgMatcher = EMOJI_IMG_PATTERN.matcher(sb.toString());
        StringBuffer imgSb = new StringBuffer();
        while (imgMatcher.find()) {
            String emojiName = imgMatcher.group(1);
            String description = getEmojiDescription(emojiName);
            imgMatcher.appendReplacement(imgSb, "[" + description + "]");
        }
        imgMatcher.appendTail(imgSb);

        return imgSb.toString();
    }

    /**
     * 预加载所有表情到缓存
     */
    public static void preloadAllEmojis() {
        int loaded = 0;
        for (String emojiName : EMOJI_DESCRIPTIONS.keySet()) {
            if (convertEmojiToBase64(emojiName) != null) {
                loaded++;
            }
        }
        if (loaded == EMOJI_DESCRIPTIONS.size()) {
            log.info("预加载表情图片完成，共 {} 个", loaded);
        } else {
            log.warn("表情图片预加载不完整，成功 {} 个，应有 {} 个",
                    loaded, EMOJI_DESCRIPTIONS.size());
        }
    }

    /**
     * 清空表情缓存
     */
    public static void clearCache() {
        emojiBase64Cache.clear();
        log.info("表情图片缓存已清空");
    }

    /**
     * 获取缓存中的表情数量
     */
    public static int getCachedEmojiCount() {
        return emojiBase64Cache.size();
    }
}
