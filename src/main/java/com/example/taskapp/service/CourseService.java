package com.example.taskapp.service;

import com.example.taskapp.mapper.CourseMapper;
import com.example.taskapp.model.CourseSummary;
import com.example.taskapp.model.CourseDetail;
import com.example.taskapp.model.AdminCourseSummary;
import com.example.taskapp.model.CourseForm;
import com.example.taskapp.model.AdminCourseDetail;
import com.example.taskapp.model.CourseUpdateResult;
import com.example.taskapp.model.CoursePublicationResult;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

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
        form.setPublicationStatus(status);
        var errors = form.validateRequiredFields("PUBLIC".equals(status));
        if (errors.isEmpty()) {
            form.clearBlankOptionalFields();
            courseMapper.updateCourse(id, form);
        }
        return new CourseUpdateResult(status, course.getTitle(), errors);
    }

    public enum DeleteResult { DELETED, PUBLIC, NOT_FOUND, FAILED }

    @Transactional
    public DeleteResult deleteCourse(Long id) {
        var course = courseMapper.findCourseByIdForUpdate(id);
        if (course != null && "PRIVATE".equals(course.getPublicationStatus())) {
            if (courseMapper.deletePrivateCourse(id) == 1) {
                return DeleteResult.DELETED;
            }
            course = courseMapper.findCourseByIdForUpdate(id);
        }
        if (course == null) {
            return DeleteResult.NOT_FOUND;
        }
        return "PUBLIC".equals(course.getPublicationStatus()) ? DeleteResult.PUBLIC : DeleteResult.FAILED;
    }

    @Transactional
    public CoursePublicationResult changePublicationStatus(Long id, String targetStatus, CourseForm submitted) {
        AdminCourseDetail saved = courseMapper.findCourseByIdForUpdate(id);
        if (saved == null) {
            throw new CourseNotFoundException();
        }
        String currentStatus = saved.getPublicationStatus();
        submitted.setPublicationStatus(currentStatus);
        if (!"PUBLIC".equals(targetStatus) && !"PRIVATE".equals(targetStatus)) {
            return new CoursePublicationResult(currentStatus, Map.of(), "公開状態の変更先が正しくありません。");
        }
        if ("PUBLIC".equals(targetStatus)) {
            if (!sameText(saved.getTitle(), submitted.getTitle())
                    || !sameText(saved.getSummary(), submitted.getSummary())
                    || !sameText(saved.getToolsAndMaterials(), submitted.getToolsAndMaterials())
                    || !sameText(saved.getCuttingInstructions(), submitted.getCuttingInstructions())) {
                return new CoursePublicationResult(currentStatus, Map.of(), "先に保存するか、変更を取り消してください");
            }
            var errors = CourseForm.from(saved).validateRequiredFields(true);
            if (!errors.isEmpty()) {
                return new CoursePublicationResult(currentStatus, errors, "公開に必要な項目が不足しています。該当欄を入力して保存してください。");
            }
        }
        if (!targetStatus.equals(currentStatus)) {
            courseMapper.updatePublicationStatus(id, targetStatus);
        }
        return new CoursePublicationResult(targetStatus, Map.of(), null);
    }

    // Browsers normalize textarea line endings and render null text as empty.
    private static boolean sameText(String saved, String submitted) {
        return normalizeText(saved).equals(normalizeText(submitted));
    }

    private static String normalizeText(String value) {
        return value == null ? "" : value.replace("\r\n", "\n").replace('\r', '\n');
    }
}
