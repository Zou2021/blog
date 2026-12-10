package com.zou.blog.web.controller.admin;

import com.zou.blog.model.domain.Music;
import com.zou.blog.model.dto.NeteaseSong;
import com.zou.blog.service.MusicPlaybackProbe;
import com.zou.blog.service.MusicService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 后台维护博客音乐播放列表。
 */
@Controller
@RequestMapping(value = "/admin/music")
public class MusicController extends BaseController {

    @Autowired
    private MusicService musicService;

    @GetMapping
    public String music(Model model,
                        @RequestParam(value = "keyword", required = false) String keyword) {
        fill(model, keyword, null);
        return "admin/admin_music";
    }

    @GetMapping(value = "/edit")
    public String edit(Model model,
                       @RequestParam(value = "id") Integer id,
                       @RequestParam(value = "keyword", required = false) String keyword) {
        fill(model, keyword, musicService.findById(id));
        return "admin/admin_music";
    }

    @PostMapping(value = "/save")
    public String save(Music music, RedirectAttributes attributes) {
        if (music.getTitle() == null || music.getTitle().trim().isEmpty()) {
            attributes.addFlashAttribute("error", "曲名不能为空");
            return "redirect:/admin/music";
        }
        if (music.getAudioUrl() == null || music.getAudioUrl().trim().isEmpty()) {
            attributes.addFlashAttribute("error", "音频地址不能为空");
            return "redirect:/admin/music";
        }
        musicService.save(music);
        attributes.addFlashAttribute("message", "已保存《" + music.getTitle() + "》");
        return "redirect:/admin/music";
    }

    /** 删除走 POST：和友链一样带 CSRF，GET 改数据不合适。 */
    @PostMapping(value = "/remove")
    public String remove(@RequestParam(value = "id") Integer id, RedirectAttributes attributes) {
        Music music = musicService.findById(id);
        musicService.delete(id);
        attributes.addFlashAttribute("message",
                music == null ? "已删除" : "已删除《" + music.getTitle() + "》");
        return "redirect:/admin/music";
    }

    @PostMapping(value = "/toggle")
    public String toggle(@RequestParam(value = "id") Integer id, RedirectAttributes attributes) {
        musicService.toggleEnabled(id);
        attributes.addFlashAttribute("message", "已切换上架状态");
        return "redirect:/admin/music";
    }

    /**
     * 一键添加：把搜索结果里的某一首直接入库，不用再走一遍表单。
     *
     * <p>只回传歌曲 ID，其余字段由服务端重新解析，和直链导入拿到的是同一份数据。</p>
     */
    @PostMapping(value = "/add")
    public String add(@RequestParam(value = "songId") String songId,
                      @RequestParam(value = "keyword", required = false) String keyword,
                      RedirectAttributes attributes) {
        try {
            // 放不了整首的（版权受限、只有 30 秒试听）在服务层就拒绝了，不会入库
            Music added = musicService.addFromNetease(songId);
            attributes.addFlashAttribute("message", "已添加《" + added.getTitle() + "》，访客可完整播放，已上架");
        } catch (IllegalArgumentException e) {
            attributes.addFlashAttribute("error", e.getMessage());
        }
        return redirectToSearch(keyword);
    }

    /**
     * 用网易云歌曲 ID / 链接把曲目信息带出来，填进表单让人确认后再保存。
     *
     * <p>刻意不直接入库：拉回来的曲名艺人未必是想要的，外链也可能失效，
     * 先让人看一眼。</p>
     */
    @PostMapping(value = "/resolve")
    public String resolve(@RequestParam(value = "source") String source,
                          RedirectAttributes attributes) {
        try {
            Music resolved = musicService.resolveFromNetease(source);
            attributes.addFlashAttribute("music", resolved);

            String name = resolved.getTitle() == null || resolved.getTitle().isEmpty()
                    ? "这首歌" : "《" + resolved.getTitle() + "》";
            MusicPlaybackProbe.Result playback =
                    musicService.checkPlayback(resolved.getAudioUrl(), resolved.getDuration());
            if (playback.isPlayable()) {
                attributes.addFlashAttribute("message", "已带出" + name + "，访客可完整播放，确认后点保存");
            } else {
                attributes.addFlashAttribute("error", "已带出" + name + "的信息，但" + playback.getReason()
                        + "。把完整音频传到自己的图床再把直链填到下面，才放得出来。");
            }
        } catch (IllegalArgumentException e) {
            attributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/music";
    }

    /**
     * 一次搜索出两份结果：库里已有的曲目，和网易云上搜到的候选。
     *
     * <p>网易云那边搜不通不能把整个页面拖垮——后台列表是自己的数据，
     * 外部接口挂了照样要能维护，所以失败只转成一条提示。</p>
     */
    private void fill(Model model, String keyword, Music editing) {
        List<Music> list = musicService.findAll(keyword);
        model.addAttribute("musicList", list);
        model.addAttribute("keyword", keyword);

        List<NeteaseSong> neteaseSongs = new ArrayList<>();
        if (keyword != null && !keyword.trim().isEmpty()) {
            try {
                neteaseSongs = musicService.searchNetease(keyword);
            } catch (IllegalArgumentException e) {
                model.addAttribute("neteaseError", e.getMessage());
            }
        }
        model.addAttribute("neteaseSongs", neteaseSongs);

        if (editing != null) {
            model.addAttribute("music", editing);
        }
    }

    /** 操作完回到原来的搜索结果上，不要把人甩回空列表。 */
    private String redirectToSearch(String keyword) {
        if (keyword == null || keyword.trim().isEmpty()) {
            return "redirect:/admin/music";
        }
        return "redirect:/admin/music?keyword="
                + UriUtils.encodeQueryParam(keyword.trim(), StandardCharsets.UTF_8);
    }
}
