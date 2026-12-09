package com.example.taskapp.service;

public class CourseNotFoundException extends RuntimeException {

    public CourseNotFoundException() {
        super("講座が見つかりません");
    }
}
