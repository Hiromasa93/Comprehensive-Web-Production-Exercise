package com.example.taskapp.model;

import java.util.Map;

public record CoursePublicationResult(String publicationStatus, Map<String, String> fieldErrors, String errorMessage) {
}
