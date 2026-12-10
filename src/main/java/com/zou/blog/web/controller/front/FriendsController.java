package com.zou.blog.web.controller.front;

import com.total.ai.AiAdmission;
import com.zou.blog.model.domain.Link;
import com.zou.blog.service.FriendApplications;
import com.zou.blog.service.LinksService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import javax.servlet.http.HttpServletRequest;

@Controller
@RequestMapping("/friends")
public class FriendsController extends FrontPageController {
    private final FriendApplications applications;
    private final LinksService links;
    private final AiAdmission submissions = new AiAdmission(300, 8);

    public FriendsController(FriendApplications applications, LinksService links) {
        this.applications = applications;
        this.links = links;
    }

    @GetMapping
    public String page(Model model) {
        addWeatherPlaceholder(model);
        model.addAttribute("links", links.findLinks());
        if (!model.containsAttribute("application")) model.addAttribute("application", new Link());
        return render("friends");
    }

    @PostMapping("/apply")
    public String apply(@RequestParam String linkName, @RequestParam String linkUrl, @RequestParam String linkLogo,
                        @RequestParam String linkDescribe, HttpServletRequest request, RedirectAttributes flash) {
        Link form = new Link();
        form.setLinkName(linkName);
        form.setLinkUrl(linkUrl);
        form.setLinkLogo(linkLogo);
        form.setLinkDescribe(linkDescribe);
        String error;
        try {
            if (!CommentPhotoController.fromThisSite(request)) throw new IllegalArgumentException("请从本站友链页提交申请。");
            submissions.count(CommentPhotoController.clientIp(request), 4, 20);
            applications.submit(form);
            flash.addFlashAttribute("received", true);
            return "redirect:/friends#apply";
        } catch (DuplicateKeyException e) {
            error = "这个站点已有待审核申请，请耐心等待。";
        } catch (AiAdmission.Limit e) {
            error = "申请过于频繁，请稍后再试。";
        } catch (IllegalArgumentException e) {
            error = e.getMessage();
        }
        flash.addFlashAttribute("applicationError", error);
        flash.addFlashAttribute("application", form);
        return "redirect:/friends#apply";
    }
}
