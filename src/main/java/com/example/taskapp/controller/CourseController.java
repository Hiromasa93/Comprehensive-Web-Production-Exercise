package com.example.taskapp.controller;

import com.example.taskapp.service.CourseService;
import com.example.taskapp.model.CourseDetail;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.server.ResponseStatusException;

@Controller
public class CourseController {

    private final CourseService courseService;

    public CourseController(CourseService courseService) {
        this.courseService = courseService;
    }

    @GetMapping("/courses")
    public String showPublicCourses(Model model) {
        model.addAttribute("courses", courseService.findPublicCourses());
        return "courses/list";
    }

    @GetMapping("/courses/{id}")
    public String showPublicCourse(@PathVariable("id") Long id, Model model) {
        CourseDetail course = courseService.findPublicCourseById(id);
        if (course == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "講座が見つかりません");
        }
        model.addAttribute("course", course);
        return "courses/detail";
    }
}
