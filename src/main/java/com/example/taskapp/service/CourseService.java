package com.example.taskapp.service;

import com.example.taskapp.mapper.CourseMapper;
import com.example.taskapp.model.CourseSummary;
import com.example.taskapp.model.CourseDetail;
import org.springframework.stereotype.Service;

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
}
