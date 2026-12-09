package com.example.taskapp.controller;

import com.example.taskapp.model.CourseForm;
import com.example.taskapp.service.CourseService;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

@Controller
@RequestMapping("/admin/courses")
public class AdminCourseController {

    private final CourseService courseService;

    public AdminCourseController(CourseService courseService) {
        this.courseService = courseService;
    }

    @InitBinder("courseForm")
    public void bindCourseForm(WebDataBinder binder) {
        binder.setAllowedFields("title", "summary", "toolsAndMaterials", "cuttingInstructions");
    }

    @GetMapping
    public String showCourses(Model model) {
        try {
            model.addAttribute("courses", courseService.findAllCourses());
        } catch (DataAccessException exception) {
            model.addAttribute("loadError", "講座一覧を取得できませんでした。時間をおいて再試行してください。");
        }
        return "admin/courses/list";
    }

    @GetMapping("/new")
    public String showNewCourse(Model model) {
        model.addAttribute("courseForm", new CourseForm());
        return "admin/courses/new";
    }

    @PostMapping
    public String saveDraft(@ModelAttribute("courseForm") CourseForm form,
                            BindingResult bindingResult, Model model) {
        if (form.getTitle() == null || form.getTitle().codePoints()
                .allMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c))) {
            bindingResult.rejectValue("title", "required", "講座名を入力してください。");
        }
        if (bindingResult.hasErrors()) {
            return "admin/courses/new";
        }
        try {
            courseService.saveDraft(form);
        } catch (DataAccessException exception) {
            model.addAttribute("saveError", "下書きを保存できませんでした。時間をおいて再試行してください。");
            return "admin/courses/new";
        }
        return "redirect:/admin/courses";
    }
}
