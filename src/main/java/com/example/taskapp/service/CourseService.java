package com.example.taskapp.service;

import com.example.taskapp.mapper.CourseMapper;
import com.example.taskapp.model.CourseSummary;
import com.example.taskapp.model.CourseDetail;
import com.example.taskapp.model.AdminCourseSummary;
import com.example.taskapp.model.CourseForm;
import com.example.taskapp.model.AdminCourseDetail;
import com.example.taskapp.model.CourseUpdateResult;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class CourseService {

    private final CourseMapper courseMapper;

    public CourseService(CourseMapper courseMapper) {
        this.courseMapper = courseMapper;
    }

    public List<CourseSummary> findPublicCourses() {
        return courseMapper.findPublicCourses();
    }

    public CourseDetail findPublicCourseById(Long id) {
        return courseMapper.findPublicCourseById(id);
    }

    public List<AdminCourseSummary> findAllCourses() {
        return courseMapper.findAllCourses();
    }

    public void saveDraft(CourseForm form) {
        courseMapper.insertDraft(form);
    }

    public AdminCourseDetail findCourseForEdit(Long id) {
        AdminCourseDetail course = courseMapper.findCourseById(id);
        if (course == null) {
            throw new CourseNotFoundException();
        }
        return course;
    }

    @Transactional
    public CourseUpdateResult updateCourse(Long id, CourseForm form) {
        AdminCourseDetail course = courseMapper.findCourseByIdForUpdate(id);
        if (course == null) {
            throw new CourseNotFoundException();
        }
        String status = course.getPublicationStatus();
        String requestedStatus = form.getPublicationStatus();
        var errors = form.validateRequiredFields("PUBLIC".equals(requestedStatus));
        if (!"PUBLIC".equals(requestedStatus) && !"PRIVATE".equals(requestedStatus)) {
            errors.put("publicationStatus", "公開状態を選択してください。");
        }
        if (errors.isEmpty()) {
            courseMapper.updateCourse(id, form);
        }
        return new CourseUpdateResult(status, errors);
    }
}
