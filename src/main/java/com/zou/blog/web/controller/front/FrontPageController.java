package com.zou.blog.web.controller.front;

import com.zou.blog.model.dto.MaydayConst;
import com.zou.blog.service.weather.WeatherService;
import com.zou.blog.web.controller.admin.BaseController;
import org.springframework.ui.Model;

/**
 * 前台各控制器的共用部分：页面里的天气占位、每页条数的夹紧。
 * 2026-10-13 IndexController 按路由拆成五个控制器时抽出（逻辑未改）。
 */
abstract class FrontPageController extends BaseController {

    /**
     * 页面里的天气只放占位。IP 定位 + 天气接口对新访客要 0.2~0.7 秒，以前每个页面渲染前都同步等它
     * （2026-09-25 的日志里，低峰时段页面 p50 150~450ms 的大头就是这个）；现在页面先出，
     * 浏览器再来取 {@link IndexController#weatherFragment}。
     */
    public void addWeatherPlaceholder(Model model) {
        model.addAttribute("weather", WeatherService.pending());
    }

    /**
     * 夹紧客户端传入的每页条数。
     *
     * <p>页码早就用 MaydayConst.MAX_PAGE 夹过了，每页条数一直没有——而它是免鉴权
     * 的公开参数，会一路传到 CommentServiceImpl.getPageNumber 里当除数：
     * ?size=0 直接就是 ArithmeticException，500 打脸。带 commentId 的深链
     * （跳转到指定评论）本来就是正常用法，触发它不需要任何构造技巧。</p>
     *
     * <p>上限同时挡住 ?size=999999 这类请求——那会把整张评论表拉进内存再完整
     * 渲染一遍，同样不需要登录。越界一律退回默认值，与 page 的处理方式一致。</p>
     */
    protected int normalizePageSize(int size, int defaultSize) {
        return size < 1 || size > MaydayConst.MAX_PAGE_SIZE ? defaultSize : size;
    }
}
