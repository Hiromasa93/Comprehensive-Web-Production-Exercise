import com.example.taskapp.controller.AdminCourseController;
import com.example.taskapp.mapper.CourseMapper;
import com.example.taskapp.model.*;
import com.example.taskapp.service.*;
import org.springframework.context.annotation.*;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.*;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.*;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.validation.BeanPropertyBindingResult;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import java.nio.file.*;
import java.util.*;

public class VerifyCourseEdit {
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    static AdminCourseDetail course(String status) {
        var course = new AdminCourseDetail();
        course.setPublicationStatus(status);
        course.setTitle("saved title");
        return course;
    }
    static CourseForm validForm() {
        var form = new CourseForm();
        form.setTitle("title"); form.setSummary("summary");
        form.setToolsAndMaterials("tools"); form.setCuttingInstructions("cutting");
        return form;
    }
    static class FakeMapper implements CourseMapper {
        String status = "PUBLIC";
        boolean locked;
        boolean fail;
        int updates;
        public List<CourseSummary> findPublicCourses() { return List.of(); }
        public CourseDetail findPublicCourseById(Long id) { return null; }
        public List<AdminCourseSummary> findAllCourses() { return List.of(); }
        public int insertDraft(CourseForm form) { return 1; }
        public AdminCourseDetail findCourseById(Long id) { return course("PRIVATE"); }
        public AdminCourseDetail findCourseByIdForUpdate(Long id) {
            check(TransactionSynchronizationManager.isActualTransactionActive(), "Lock read outside transaction");
            locked = true;
            return id == 9999L ? null : course(status);
        }
        public int updateCourse(Long id, CourseForm form) {
            check(locked && TransactionSynchronizationManager.isActualTransactionActive(), "Update before locked read or outside transaction");
            if (fail) throw new DataAccessResourceFailureException("simulated failure");
            updates++;
            return 1;
        }
    }
    static class TestTransactions extends AbstractPlatformTransactionManager {
        FakeMapper mapper;
        int commits;
        int rollbacks;
        TestTransactions(FakeMapper mapper) { this.mapper = mapper; }
        protected Object doGetTransaction() { return new Object(); }
        protected void doBegin(Object transaction, TransactionDefinition definition) { mapper.locked = false; }
        protected void doCommit(DefaultTransactionStatus status) { commits++; }
        protected void doRollback(DefaultTransactionStatus status) { rollbacks++; }
    }
    @Configuration(proxyBeanMethods=false)
    @EnableTransactionManagement
    static class TestConfig {
        @Bean FakeMapper courseMapper() { return new FakeMapper(); }
        @Bean TestTransactions transactionManager(FakeMapper mapper) { return new TestTransactions(mapper); }
        @Bean CourseService courseService(FakeMapper mapper) { return new CourseService(mapper); }
    }
    public static void main(String[] args) throws Exception {
        try (var context = new AnnotationConfigApplicationContext(TestConfig.class)) {
            var mapper = context.getBean(FakeMapper.class);
            var service = context.getBean(CourseService.class);
            var tx = context.getBean(TestTransactions.class);
            check(service.updateCourse(6L, validForm()).fieldErrors().isEmpty(), "PUBLIC valid form rejected");
            check(mapper.updates == 1 && tx.commits == 1, "PUBLIC update not committed");
            System.out.println("PASS PUBLIC four-field update runs after lock read inside transaction");
            for (String blank : new String[]{"", " ", "\u3000", " \t\r\n\u3000"}) {
                var form = new CourseForm();
                form.setTitle(blank); form.setSummary(blank);
                form.setToolsAndMaterials(blank); form.setCuttingInstructions(blank);
                var result = service.updateCourse(6L, form);
                check(result.fieldErrors().size() == 4 && mapper.updates == 1, "PUBLIC missing input updated database");
                check(result.publicationStatus().equals("PUBLIC"), "Did not use locked database status");
            }
            for (String field : new String[]{"title", "summary", "toolsAndMaterials", "cuttingInstructions"}) {
                var form = validForm();
                switch (field) {
                    case "title" -> form.setTitle(null);
                    case "summary" -> form.setSummary(null);
                    case "toolsAndMaterials" -> form.setToolsAndMaterials(null);
                    case "cuttingInstructions" -> form.setCuttingInstructions(null);
                }
                check(service.updateCourse(6L, form).fieldErrors().keySet().equals(Set.of(field)), "Incorrect field validation: " + field);
            }
            check(mapper.updates == 1, "Invalid PUBLIC input reached update");
            System.out.println("PASS PUBLIC missing fields, Unicode whitespace and null rejected without UPDATE using current locked state");
            var controller = new AdminCourseController(service);
            var form = new CourseForm();
            form.setSummary("<script>retained</script>");
            var errors = new BeanPropertyBindingResult(form, "courseForm");
            var model = new ExtendedModelMap();
            model.addAttribute("courseForm", form);
            check(controller.updateCourse(6L, form, errors, model).equals("admin/courses/edit"), "Validation did not return form");
            check(errors.hasFieldErrors("title") && errors.hasFieldErrors("toolsAndMaterials") && errors.hasFieldErrors("cuttingInstructions"), "Missing field errors");
            check(model.get("courseForm") == form && form.getSummary().equals("<script>retained</script>"), "Input not retained");
            check(model.get("publicationStatus").equals("PUBLIC"), "Status not retained");
            check(mapper.updates == 1, "Invalid controller form updated database");
            System.out.println("PASS PUBLIC controller field errors and submitted input retained");
            mapper.status = "PRIVATE";
            form = new CourseForm(); form.setTitle("title only");
            check(service.updateCourse(6L, form).fieldErrors().isEmpty(), "PRIVATE title only rejected");
            mapper.fail = true;
            int before = tx.rollbacks;
            var failureErrors = new BeanPropertyBindingResult(form, "courseForm");
            var failureModel = new ExtendedModelMap(); failureModel.addAttribute("courseForm", form);
            check(controller.updateCourse(6L, form, failureErrors, failureModel).equals("admin/courses/edit"), "Failure did not return form");
            check(tx.rollbacks == before + 1 && failureModel.containsAttribute("saveError") && failureModel.get("courseForm") == form, "Failure rollback or input retention failed");
            System.out.println("PASS database failure rolls back transaction and returns retained form with retry message");
            mapper.fail = false;
            try { service.updateCourse(9999L, form); throw new AssertionError("Missing ID accepted"); }
            catch (CourseNotFoundException expected) { }
        }
        var config = new org.apache.ibatis.session.Configuration();
        config.setMapUnderscoreToCamelCase(true);
        try (var input = Files.newInputStream(Path.of("src/main/resources/mapper/CourseMapper.xml"))) {
            new XMLMapperBuilder(input, config, "mapper/CourseMapper.xml", config.getSqlFragments()).parse();
        }
        String prefix = "com.example.taskapp.mapper.CourseMapper.";
        String lockSql = config.getMappedStatement(prefix + "findCourseByIdForUpdate").getBoundSql(Map.of("id", 6L)).getSql();
        var bound = config.getMappedStatement(prefix + "updateCourse").getBoundSql(Map.of("id", 6L, "form", validForm()));
        check(lockSql.contains("FOR UPDATE") && !lockSql.contains("'PUBLIC'"), "Incorrect lock SQL");
        check(bound.getParameterMappings().size() == 5 && bound.getSql().contains("updated_at = CURRENT_TIMESTAMP") && !bound.getSql().contains("publication_status") && !bound.getSql().contains("created_at"), "Incorrect update SQL");
        System.out.println("PASS real mapper SQL: FOR UPDATE, bound parameters, content and updated_at only");
    }
}
