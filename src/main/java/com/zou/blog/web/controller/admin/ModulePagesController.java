package com.zou.blog.web.controller.admin;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@Controller
public class ModulePagesController {
    @GetMapping("/admin/chat")
    public String chat() {return "redirect:/admin/chat/dashboard";}
    @GetMapping("/admin/chat/{page:dashboard|users|sessions|shares|coupons|feedback}")
    public String chatPage(@PathVariable String page) {return "admin/chat/"+page;}
    @GetMapping("/admin/zjh")
    public String game() {return "admin/zjh";}
}
