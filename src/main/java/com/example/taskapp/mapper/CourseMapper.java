package com.example.taskapp.mapper;

import com.example.taskapp.model.CourseSummary;
import com.example.taskapp.model.CourseDetail;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface CourseMapper {

    List<CourseSummary> findPublicCourses();

    CourseDetail findPublicCourseById(@Param("id") Long id);
}
