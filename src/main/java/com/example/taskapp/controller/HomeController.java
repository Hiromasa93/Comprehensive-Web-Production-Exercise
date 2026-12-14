package com.example.taskapp.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class HomeController {

    @GetMapping("/")
    public String home() {
        return "home";
    }

    @GetMapping("/getting-started")
    public String gettingStarted(Model model) {
        model.addAttribute("title", "はじめての方へ");
        return "coming-soon";
    }

    @GetMapping("/faq")
    public String faq(Model model) {
        model.addAttribute("title", "よくある質問");
        return "coming-soon";
    }
}
