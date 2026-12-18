package com.example.taskapp.model;

import java.util.LinkedHashMap;
import java.util.Map;

public class CourseForm {

    private String title = "";
    private String summary = "";
    private String toolsAndMaterials = "";
    private String cuttingInstructions = "";
    private String publicationStatus;

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }
    public String getToolsAndMaterials() { return toolsAndMaterials; }
    public void setToolsAndMaterials(String toolsAndMaterials) { this.toolsAndMaterials = toolsAndMaterials; }
    public String getCuttingInstructions() { return cuttingInstructions; }
    public void setCuttingInstructions(String cuttingInstructions) { this.cuttingInstructions = cuttingInstructions; }

    public String getPublicationStatus() { return publicationStatus; }
    public void setPublicationStatus(String publicationStatus) { this.publicationStatus = publicationStatus; }

    public static CourseForm from(AdminCourseDetail course) {
        CourseForm form = new CourseForm();
        form.setTitle(course.getTitle());
        form.setSummary(course.getSummary());
        form.setToolsAndMaterials(course.getToolsAndMaterials());
        form.setCuttingInstructions(course.getCuttingInstructions());
        form.setPublicationStatus(course.getPublicationStatus());
        return form;
    }

    public Map<String, String> validateRequiredFields(boolean publicCourse) {
        Map<String, String> errors = new LinkedHashMap<>();
        require(errors, "title", title, "講座名");
        if (publicCourse) {
            require(errors, "summary", summary, "概要");
            require(errors, "toolsAndMaterials", toolsAndMaterials, "道具と材料");
            require(errors, "cuttingInstructions", cuttingInstructions, "裁断工程の説明");
        }
        return errors;
    }

    public static boolean isBlank(String value) {
        return value == null || value.codePoints()
                .allMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c));
    }

    public void clearBlankOptionalFields() {
        if (isBlank(summary)) summary = "";
        if (isBlank(toolsAndMaterials)) toolsAndMaterials = "";
        if (isBlank(cuttingInstructions)) cuttingInstructions = "";
    }

    private static void require(Map<String, String> errors, String field, String value, String label) {
        if (isBlank(value)) {
            errors.put(field, label + "を入力してください。");
        }
    }
}
