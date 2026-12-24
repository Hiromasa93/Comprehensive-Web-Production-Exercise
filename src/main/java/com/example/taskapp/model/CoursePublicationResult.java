package com.example.taskapp.model;

import java.util.Map;

public record CoursePublicationResult(String publicationStatus, Map<String, String> fieldErrors,
                                      String errorMessage, boolean alreadyInState) {
    public CoursePublicationResult(String publicationStatus, Map<String, String> fieldErrors, String errorMessage) {
        this(publicationStatus, fieldErrors, errorMessage, false);
    }

    public boolean canProceed() {
        return !alreadyInState && errorMessage == null;
    }
}
