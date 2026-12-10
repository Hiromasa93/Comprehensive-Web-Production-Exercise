package com.example.taskapp.controller;

import com.example.taskapp.model.CourseForm;
import com.example.taskapp.service.CourseService;
import com.example.taskapp.service.CourseNotFoundException;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/admin/courses")
public class AdminCourseController {

    private final CourseService courseService;

    public AdminCourseController(CourseService courseService) {
        this.courseService = courseService;
    }

    @InitBinder("courseForm")
    public void bindCourseForm(WebDataBinder binder) {
        binder.setAllowedFields("title", "summary", "toolsAndMaterials", "cuttingInstructions", "publicationStatus");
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
        form.validateRequiredFields(false).forEach((field, message) ->
                bindingResult.rejectValue(field, "required", message));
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

    @GetMapping("/{id}/edit")
    public String showEditCourse(@PathVariable("id") Long id, Model model) {
        model.addAttribute("courseId", id);
        try {
            var course = courseService.findCourseForEdit(id);
            model.addAttribute("courseForm", CourseForm.from(course));
            model.addAttribute("publicationStatus", course.getPublicationStatus());
        } catch (DataAccessException exception) {
            model.addAttribute("loadError", "講座を取得できませんでした。時間をおいて再試行してください。");
        }
        return "admin/courses/edit";
    }

    @PatchMapping(value = "/{id}", params = "!action")
    public String updateCourse(@PathVariable("id") Long id,
                               @ModelAttribute("courseForm") CourseForm form,
                               BindingResult bindingResult, Model model) {
        model.addAttribute("courseId", id);
        try {
            var result = courseService.updateCourse(id, form);
            model.addAttribute("publicationStatus", result.publicationStatus());
            result.fieldErrors().forEach((field, message) ->
                    bindingResult.rejectValue(field, "required", message));
            if (bindingResult.hasErrors()) {
                return "admin/courses/edit";
            }
        } catch (DataAccessException exception) {
            model.addAttribute("saveError", "保存できませんでした。時間をおいて再試行してください。");
            return "admin/courses/edit";
        }
        return "redirect:/admin/courses/" + id + "/edit";
    }

    @PatchMapping(value = "/{id}", params = "action=publication")
    public String changePublicationStatus(@PathVariable("id") Long id,
                                         @RequestParam("targetPublicationStatus") String targetStatus,
                                         @ModelAttribute("courseForm") CourseForm form,
                                         BindingResult bindingResult, Model model,
                                         RedirectAttributes redirectAttributes) {
        model.addAttribute("courseId", id);
        try {
            // Keep a known state available if the transactional update fails.
            model.addAttribute("publicationStatus", courseService.findCourseForEdit(id).getPublicationStatus());
            var result = courseService.changePublicationStatus(id, targetStatus, form);
            model.addAttribute("publicationStatus", result.publicationStatus());
            result.fieldErrors().forEach((field, message) ->
                    bindingResult.rejectValue(field, "required", message));
            if (result.errorMessage() != null) {
                model.addAttribute("saveError", result.errorMessage());
                return "admin/courses/edit";
            }
        } catch (DataAccessException exception) {
            form.setPublicationStatus((String) model.getAttribute("publicationStatus"));
            model.addAttribute("saveError", "公開状態を変更できませんでした。時間をおいて再試行してください。");
            return "admin/courses/edit";
        }
        redirectAttributes.addFlashAttribute("publicationMessage",
                "PUBLIC".equals(targetStatus) ? "講座を公開しました。" : "講座を非公開にしました。");
        return "redirect:/admin/courses/" + id + "/edit";
    }

    @ExceptionHandler(CourseNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public String courseNotFound() {
        return "admin/courses/not-found";
    }
}
