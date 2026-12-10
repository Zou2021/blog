package com.zou.blog.web.controller.front;

import com.zou.blog.service.DailyQuoteService;
import com.zou.blog.util.IpParseUtil;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import java.util.Map;

/**
 * 不走文章系统的独立页面：烟花、疫情地图、箴言、倒计时，以及每日一句代理接口。
 * 2026-10-13 从 IndexController 拆出（逻辑未改）。
 */
@Controller
public class CustomPageController extends FrontPageController {
    @Resource
    private DailyQuoteService dailyQuoteService;

    /**
     * 烟花
     */
    @GetMapping(value = {"fireworks"})
    public String fireworks(Model model, HttpServletRequest request) {
        // 调用方法渲染首页
        String ip = IpParseUtil.getIpAddr(request);
        model.addAttribute("ip", ip);
        return this.render("fireworks");
    }

    /**
     * 疫情地图
     */
    @GetMapping(value = {"map"})
    public String map(Model model) {
        // 调用方法渲染首页
        return this.render("map");
    }

    /**
     * 箴言页面
     */
    @GetMapping(value = {"proverbs"})
    public String proverbs(Model model) {
        // 调用方法渲染首页
        return this.render("proverbs");
    }

    /**
     * 考研倒计时
     */
    @GetMapping(value = {"postgraduate"})
    public String postgraduate(Model model) {
        // 调用方法渲染首页
        return this.render("postgraduate");
    }

    /**
     * 获取每日一句（代理有道词典API）
     *
     * @return 每日一句JSON数据
     */
    @GetMapping(value = "/api/daily-quote", produces = "application/json;charset=UTF-8")
    @ResponseBody
    public Map<String, String> getDailyQuote() {
        return dailyQuoteService.getQuote();
    }

    /**
     * 获取每日一句音频URL（代理有道词典API，解决CORS问题）
     *
     * @return 音频URL JSON数据
     */
    @GetMapping(value = "/api/daily-quote/voice", produces = "application/json;charset=UTF-8")
    @ResponseBody
    public Map<String, Object> getDailyQuoteVoice() {
        return dailyQuoteService.getVoice();
    }
}
