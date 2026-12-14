package com.example.taskapp.mapper;

import com.example.taskapp.model.CourseSummary;
import com.example.taskapp.model.CourseDetail;
import com.example.taskapp.model.AdminCourseSummary;
import com.example.taskapp.model.CourseForm;
import com.example.taskapp.model.AdminCourseDetail;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface CourseMapper {

    List<CourseSummary> findPublicCourses();

    CourseDetail findPublicCourseById(@Param("id") Long id);

    List<AdminCourseSummary> findAllCourses();

    int insertDraft(CourseForm form);

    AdminCourseDetail findCourseById(@Param("id") Long id);

    AdminCourseDetail findCourseByIdForUpdate(@Param("id") Long id);

    int updateCourse(@Param("id") Long id, @Param("form") CourseForm form);

    int updatePublicationStatus(@Param("id") Long id, @Param("publicationStatus") String publicationStatus);

    int deletePrivateCourse(@Param("id") Long id);
}
