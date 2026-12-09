package com.example.taskapp.model;

import java.util.Map;

public record CourseUpdateResult(String publicationStatus, Map<String, String> fieldErrors) {
}
