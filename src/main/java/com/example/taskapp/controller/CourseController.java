package com.example.taskapp.controller;

import com.example.taskapp.service.CourseService;
import com.example.taskapp.model.CourseDetail;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.RecoverableDataAccessException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.server.ResponseStatusException;

@Controller
public class CourseController {

    private static final Logger log = LoggerFactory.getLogger(CourseController.class);
    private final CourseService courseService;

    public CourseController(CourseService courseService) {
        this.courseService = courseService;
    }

    @GetMapping("/courses")
    public String showPublicCourses(Model model, HttpServletResponse response) {
        try {
            model.addAttribute("courses", courseService.findPublicCourses());
            return "courses/list";
        } catch (DataAccessException failure) {
            return loadError(null, failure, model, response);
        }
    }

    @GetMapping("/courses/{id}")
    public String showPublicCourse(@PathVariable("id") String rawId, Model model, HttpServletResponse response) {
        long id = parseCourseId(rawId);
        CourseDetail course;
        try {
            course = courseService.findPublicCourseById(id);
        } catch (DataAccessException failure) {
            return loadError(id, failure, model, response);
        }
        if (course == null) {
            throw notFound();
        }
        model.addAttribute("course", course);
        return "courses/detail";
    }

    private static long parseCourseId(String value) {
        if (!value.matches("[0-9]+")) {
            throw notFound();
        }
        try {
            long id = Long.parseLong(value);
            if (id == 0) {
                throw notFound();
            }
            return id;
        } catch (NumberFormatException overflow) {
            throw notFound();
        }
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "講座が見つかりません");
    }

    private String loadError(Long id, DataAccessException failure, Model model, HttpServletResponse response) {
        boolean unavailable = failure instanceof DataAccessResourceFailureException
                || failure instanceof TransientDataAccessException
                || failure instanceof RecoverableDataAccessException;
        HttpStatus status = unavailable ? HttpStatus.SERVICE_UNAVAILABLE : HttpStatus.INTERNAL_SERVER_ERROR;
        // MyBatisの例外メッセージにはSQLや接続情報が含まれるため、型だけを記録する。
        log.error("Public course read failed: operation={}, id={}, status={}, exception={}, cause={}",
                id == null ? "list" : "detail", id, status.value(), failure.getClass().getName(),
                failure.getMostSpecificCause().getClass().getName());
        response.setStatus(status.value());
        response.setHeader("Cache-Control", "no-store");
        model.addAttribute("courseId", id);
        model.addAttribute("heading", id == null ? "公開講座一覧を取得できませんでした" : "講座情報を取得できませんでした");
        return "courses/load-error";
    }
}
