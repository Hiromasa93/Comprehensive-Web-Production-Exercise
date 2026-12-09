package com.example.taskapp.mapper;

import com.example.taskapp.model.CourseSummary;
import com.example.taskapp.model.CourseDetail;
import com.example.taskapp.model.AdminCourseSummary;
import com.example.taskapp.model.CourseForm;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface CourseMapper {

    List<CourseSummary> findPublicCourses();

    CourseDetail findPublicCourseById(@Param("id") Long id);

    List<AdminCourseSummary> findAllCourses();

    int insertDraft(CourseForm form);
}
