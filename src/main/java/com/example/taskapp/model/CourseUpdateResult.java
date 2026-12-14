package com.example.taskapp.model;

import java.util.Map;

public record CourseUpdateResult(String publicationStatus, String savedTitle, Map<String, String> fieldErrors) {
}
