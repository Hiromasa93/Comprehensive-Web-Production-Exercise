package com.example.taskapp.service;

import com.example.taskapp.mapper.CourseMapper;
import com.example.taskapp.model.CourseSummary;
import com.example.taskapp.model.CourseDetail;
import com.example.taskapp.model.AdminCourseSummary;
import com.example.taskapp.model.CourseForm;
import com.example.taskapp.model.AdminCourseDetail;
import com.example.taskapp.model.CourseUpdateResult;
import com.example.taskapp.model.CoursePublicationResult;
import org.springframework.dao.IncorrectUpdateSemanticsDataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Objects;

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

    @Transactional
    public void saveDraft(CourseForm form) {
        int count = courseMapper.insertDraft(storageValues(form));
        if (count != 1) {
            throw new IncorrectUpdateSemanticsDataAccessException("insertDraft returned " + count);
        }
    }

    // 失敗時に再表示する入力値は変更せず、保存用の値だけを整える。
    private static CourseForm storageValues(CourseForm input) {
        var values = new CourseForm();
        values.setTitle(input.getTitle());
        values.setSummary(input.getSummary());
        values.setToolsAndMaterials(input.getToolsAndMaterials());
        values.setCuttingInstructions(input.getCuttingInstructions());
        values.clearBlankOptionalFields();
        return values;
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
            var values = storageValues(form);
            int count = courseMapper.updateCourse(id, values);
            if (count != 1 && !(count == 0 && matchesStoredValues(course, values))) {
                throw new IncorrectUpdateSemanticsDataAccessException("updateCourse returned " + count);
            }
        }
        return new CourseUpdateResult(status, course.getTitle(), errors);
    }

    // 変更行数が0の場合だけ、ロック時の値と保存値を改行やNULLも含めて比較する。
    private static boolean matchesStoredValues(AdminCourseDetail course, CourseForm values) {
        return Objects.equals(course.getTitle(), values.getTitle())
                && Objects.equals(course.getSummary(), values.getSummary())
                && Objects.equals(course.getToolsAndMaterials(), values.getToolsAndMaterials())
                && Objects.equals(course.getCuttingInstructions(), values.getCuttingInstructions());
    }

    public enum DeleteResult { DELETED, PUBLIC, NOT_FOUND, FAILED, UNKNOWN_STATUS }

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
        if ("PUBLIC".equals(course.getPublicationStatus())) {
            return DeleteResult.PUBLIC;
        }
        return "PRIVATE".equals(course.getPublicationStatus()) ? DeleteResult.FAILED : DeleteResult.UNKNOWN_STATUS;
    }

    @Transactional
    public CoursePublicationResult changePublicationStatus(Long id, String targetStatus, CourseForm submitted) {
        AdminCourseDetail saved = courseMapper.findCourseByIdForUpdate(id);
        if (saved == null) {
            throw new CourseNotFoundException();
        }
        var check = validatePublication(saved, targetStatus, submitted, false);
        if (!check.canProceed()) {
            return check;
        }
        if (courseMapper.updatePublicationStatus(id, targetStatus) != 1) {
            return new CoursePublicationResult(saved.getPublicationStatus(), Map.of(), "公開状態を変更できませんでした。時間をおいて再試行してください。");
        }
        return new CoursePublicationResult(targetStatus, Map.of(), null);
    }

    public CoursePublicationResult validatePublication(AdminCourseDetail saved, String targetStatus,
                                                       CourseForm submitted, boolean beforeDialog) {
        String status = saved.getPublicationStatus();
        submitted.setPublicationStatus(status);
        if (!"PUBLIC".equals(targetStatus) && !"PRIVATE".equals(targetStatus)) {
            return new CoursePublicationResult(status, Map.of(), "公開状態の変更先が正しくありません。");
        }
        if (!"PRIVATE".equals(status) && !"PUBLIC".equals(status)) {
            return new CoursePublicationResult(status, Map.of(), "公開状態を確認し、もう一度操作してください。");
        }
        if (targetStatus.equals(status)) {
            return new CoursePublicationResult(status, Map.of(), null, true);
        }
        if ("PRIVATE".equals(targetStatus)) {
            return new CoursePublicationResult(status, Map.of(), null);
        }
        boolean changed = hasUnsavedChanges(saved, submitted);
        // 確定時は別タブで保存された必須項目の不足を優先して案内する。
        if (!changed || !beforeDialog) {
            var errors = CourseForm.from(saved).validateRequiredFields(true);
            if (!errors.isEmpty()) {
                return new CoursePublicationResult(status, errors, "公開に必要な項目が不足しています。該当欄を入力して保存してください。");
            }
        }
        return new CoursePublicationResult(status, Map.of(), changed ? "先に保存するか、変更を取り消してください" : null);
    }
    private boolean hasUnsavedChanges(AdminCourseDetail saved, CourseForm submitted) {
        return !sameText(saved.getTitle(), submitted.getTitle())
                || !sameText(saved.getSummary(), submitted.getSummary())
                || !sameText(saved.getToolsAndMaterials(), submitted.getToolsAndMaterials())
                || !sameText(saved.getCuttingInstructions(), submitted.getCuttingInstructions());
    }

    // Browsers normalize textarea line endings and render null text as empty.
    private static boolean sameText(String saved, String submitted) {
        return normalizeText(saved).equals(normalizeText(submitted));
    }

    private static String normalizeText(String value) {
        return value == null ? "" : value.replace("\r\n", "\n").replace('\r', '\n');
    }
}
