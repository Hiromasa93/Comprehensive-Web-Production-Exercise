package com.example.taskapp.service;

import com.example.taskapp.controller.AdminCourseController;
import com.example.taskapp.controller.CourseController;
import com.example.taskapp.mapper.CourseMapper;
import com.example.taskapp.model.CourseForm;
import org.junit.jupiter.api.*;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.context.annotation.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import javax.sql.DataSource;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class CoursePublicationTest {
    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    static class Config {
        @Bean DataSource dataSource() {
            return new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", "");
        }
        @Bean DataSourceTransactionManager transactionManager(DataSource dataSource) {
            return new DataSourceTransactionManager(dataSource);
        }
        @Bean CourseMapper courseMapper(DataSource dataSource) throws Exception {
            var factory = new SqlSessionFactoryBean();
            factory.setDataSource(dataSource);
            var configuration = new org.apache.ibatis.session.Configuration();
            configuration.setMapUnderscoreToCamelCase(true);
            factory.setConfiguration(configuration);
            factory.setMapperLocations(new ClassPathResource("mapper/CourseMapper.xml"));
            return new SqlSessionTemplate(Objects.requireNonNull(factory.getObject())).getMapper(CourseMapper.class);
        }
        @Bean CourseService courseService(CourseMapper mapper) { return new CourseService(mapper); }
    }

    AnnotationConfigApplicationContext context;
    CourseService service;
    JdbcTemplate jdbc;

    @BeforeEach void setUp() {
        context = new AnnotationConfigApplicationContext(Config.class);
        service = context.getBean(CourseService.class);
        jdbc = new JdbcTemplate(context.getBean(DataSource.class));
        jdbc.execute("CREATE TABLE courses (id BIGINT PRIMARY KEY, title VARCHAR(1000), summary VARCHAR(4000), tools_and_materials VARCHAR(4000), cutting_instructions VARCHAR(4000), publication_status VARCHAR(20), created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)");
        jdbc.update("INSERT INTO courses(id,title,summary,tools_and_materials,cutting_instructions,publication_status,created_at) VALUES(1,?,?,?,?,?,TIMESTAMP '2026-01-01 00:00:00')", "講座", "概要", "革\n道具", "裁断", "PRIVATE");
        jdbc.update("INSERT INTO courses(id,title,summary,tools_and_materials,cutting_instructions,publication_status,created_at) VALUES(2,?,?,?,?,?,TIMESTAMP '2026-01-02 00:00:00')", "下書き", "", "　", null, "PRIVATE");
    }
    @AfterEach void close() { context.close(); }

    CourseForm saved(long id) { return CourseForm.from(service.findCourseForEdit(id)); }
    String status(long id) { return service.findCourseForEdit(id).getPublicationStatus(); }

    @Test void publishingChangesOnlyStateAndMakesSavedContentPublic() {
        var before = jdbc.queryForMap("SELECT * FROM courses WHERE id=1");
        var result = service.changePublicationStatus(1L, "PUBLIC", saved(1));
        assertNull(result.errorMessage());
        assertEquals("PUBLIC", status(1));
        assertEquals(List.of(1L), service.findPublicCourses().stream().map(c -> c.getId()).toList());
        assertEquals("革\n道具", service.findPublicCourseById(1L).getToolsAndMaterials());
        var after = jdbc.queryForMap("SELECT * FROM courses WHERE id=1");
        for (var column : List.of("TITLE", "SUMMARY", "TOOLS_AND_MATERIALS", "CUTTING_INSTRUCTIONS", "CREATED_AT")) {
            assertEquals(before.get(column), after.get(column), column);
        }
    }

    @Test void unpublishingNeedsNoContentAndRestoresPublic404() {
        service.changePublicationStatus(1L, "PUBLIC", saved(1));
        var blank = new CourseForm();
        assertNull(service.changePublicationStatus(1L, "PRIVATE", blank).errorMessage());
        assertEquals("PRIVATE", status(1));
        assertTrue(service.findPublicCourses().isEmpty());
        assertNull(service.findPublicCourseById(1L));
        assertEquals("講座", saved(1).getTitle());
        var controller = new CourseController(service);
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> controller.showPublicCourse(1L, new ExtendedModelMap())).getStatusCode().value());
    }

    @Test void missingSavedFieldsAreReportedWithoutPublishing() {
        var result = service.changePublicationStatus(2L, "PUBLIC", saved(2));
        assertEquals(Set.of("summary", "toolsAndMaterials", "cuttingInstructions"), result.fieldErrors().keySet());
        assertEquals("PRIVATE", status(2));
        assertTrue(service.findPublicCourses().isEmpty());
    }

    @Test void allFourSavedFieldsRejectNullAndWhitespace() {
        for (String column : List.of("title", "summary", "tools_and_materials", "cutting_instructions")) {
            for (String blank : Arrays.asList(null, "", " ", "　", "\t\r\n　 ", "\u00a0")) {
                jdbc.update("UPDATE courses SET " + column + "=? WHERE id=1", blank);
                var result = service.changePublicationStatus(1L, "PUBLIC", saved(1));
                assertFalse(result.fieldErrors().isEmpty(), column);
                assertEquals("PRIVATE", status(1));
            }
            jdbc.update("UPDATE courses SET " + column + "='入力済み' WHERE id=1");
        }
    }

    @Test void unsavedChangesInEachFieldAreBlockedAndRetained() {
        for (String field : List.of("title", "summary", "toolsAndMaterials", "cuttingInstructions")) {
            var form = saved(1);
            switch (field) {
                case "title" -> form.setTitle("未保存");
                case "summary" -> form.setSummary("未保存");
                case "toolsAndMaterials" -> form.setToolsAndMaterials("未保存");
                case "cuttingInstructions" -> form.setCuttingInstructions("未保存");
            }
            var result = service.changePublicationStatus(1L, "PUBLIC", form);
            assertEquals("先に保存するか、変更を取り消してください", result.errorMessage());
            assertEquals("PRIVATE", status(1));
            assertEquals("概要", saved(1).getSummary());
        }
        // Posted complete content must not repair missing saved fields during publication.
        var form = saved(2);
        form.setSummary("未保存"); form.setToolsAndMaterials("未保存"); form.setCuttingInstructions("未保存");
        assertNotNull(service.changePublicationStatus(2L, "PUBLIC", form).errorMessage());
        assertEquals("", saved(2).getSummary());
    }

    @Test void browserLineEndingsAreNotConsideredUnsavedChanges() {
        var form = saved(1);
        form.setToolsAndMaterials("革\r\n道具");
        assertNull(service.changePublicationStatus(1L, "PUBLIC", form).errorMessage());
    }

    @Test void contentSaveCannotChangePublicationState() {
        var form = saved(1);
        form.setPublicationStatus("PUBLIC"); form.setSummary("");
        assertTrue(service.updateCourse(1L, form).fieldErrors().isEmpty());
        assertEquals("PRIVATE", status(1));
        form.setSummary("概要"); service.updateCourse(1L, form);
        service.changePublicationStatus(1L, "PUBLIC", saved(1));
        form = saved(1); form.setPublicationStatus("PRIVATE"); form.setSummary("　");
        assertTrue(service.updateCourse(1L, form).fieldErrors().containsKey("summary"));
        assertEquals("PUBLIC", status(1));
        assertEquals("概要", service.findPublicCourseById(1L).getSummary());
    }

    @Test void updateFailureRollsBackStateAndPreservesSavedContent() {
        jdbc.execute("ALTER TABLE courses ADD CONSTRAINT reject_public CHECK (publication_status <> 'PUBLIC')");
        assertThrows(DataAccessException.class, () -> service.changePublicationStatus(1L, "PUBLIC", saved(1)));
        assertEquals("PRIVATE", status(1));
        assertEquals("概要", saved(1).getSummary());
        assertTrue(service.findPublicCourses().isEmpty());
    }

    @Test void invalidTargetAndMissingIdCannotUpdate() {
        for (String invalid : Arrays.asList(null, "", "UNKNOWN")) {
            assertNotNull(service.changePublicationStatus(1L, invalid, saved(1)).errorMessage());
        }
        assertEquals("PRIVATE", status(1));
        assertThrows(CourseNotFoundException.class, () -> service.changePublicationStatus(9999L, "PUBLIC", new CourseForm()));
    }

    @Test void controllerKeepsUnsavedInputAndReportsSuccessAfterRedirect() {
        var controller = new AdminCourseController(service);
        var form = saved(1); form.setSummary("入力途中 <確認>");
        var model = new ExtendedModelMap();
        var errors = new BeanPropertyBindingResult(form, "courseForm");
        var flash = new RedirectAttributesModelMap();
        assertEquals("admin/courses/edit", controller.changePublicationStatus(1L, "PUBLIC", form, errors, model, flash));
        assertEquals("入力途中 <確認>", form.getSummary());
        assertEquals("PRIVATE", model.get("publicationStatus"));
        assertEquals("先に保存するか、変更を取り消してください", model.get("saveError"));
        form = saved(1);
        assertEquals("redirect:/admin/courses/1/edit", controller.changePublicationStatus(1L, "PUBLIC", form,
                new BeanPropertyBindingResult(form, "courseForm"), new ExtendedModelMap(), flash));
        assertEquals("講座を公開しました。", flash.getFlashAttributes().get("publicationMessage"));
    }

    @Test void controllerShowsMissingFieldsAndUpdateFailureWithPriorState() {
        var controller = new AdminCourseController(service);
        var form = saved(2);
        var errors = new BeanPropertyBindingResult(form, "courseForm");
        var model = new ExtendedModelMap();
        assertEquals("admin/courses/edit", controller.changePublicationStatus(2L, "PUBLIC", form, errors, model, new RedirectAttributesModelMap()));
        assertEquals(3, errors.getFieldErrorCount());
        jdbc.execute("ALTER TABLE courses ADD CONSTRAINT reject_public CHECK (publication_status <> 'PUBLIC')");
        form = saved(1); model = new ExtendedModelMap();
        assertEquals("admin/courses/edit", controller.changePublicationStatus(1L, "PUBLIC", form,
                new BeanPropertyBindingResult(form, "courseForm"), model, new RedirectAttributesModelMap()));
        assertEquals("PRIVATE", model.get("publicationStatus"));
        assertEquals("PRIVATE", form.getPublicationStatus());
        assertTrue(model.get("saveError").toString().contains("公開状態を変更できませんでした"));
    }
}
