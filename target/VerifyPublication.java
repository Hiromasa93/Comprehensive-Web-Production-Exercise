import com.example.taskapp.controller.AdminCourseController;
import com.example.taskapp.mapper.CourseMapper;
import com.example.taskapp.model.*;
import com.example.taskapp.service.*;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.beans.MutablePropertyValues;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import java.lang.reflect.Proxy;
import java.nio.file.*;
import java.util.*;

public class VerifyPublication {
    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
    public static void main(String[] args) throws Exception {
        var saved = new AdminCourseDetail();
        saved.setTitle("title"); saved.setPublicationStatus("PRIVATE");
        int[] updates = {0};
        var mapper = (CourseMapper) Proxy.newProxyInstance(CourseMapper.class.getClassLoader(),
            new Class<?>[]{CourseMapper.class}, (proxy, method, values) -> {
                if (method.getName().startsWith("findCourseById")) return saved;
                if (method.getName().equals("updateCourse")) {
                    updates[0]++;
                    saved.setPublicationStatus(((CourseForm) values[1]).getPublicationStatus());
                    return 1;
                }
                throw new AssertionError(method.getName());
            });
        var service = new CourseService(mapper);
        var controller = new AdminCourseController(service);
        var form = CourseForm.from(saved);
        check(form.getPublicationStatus().equals("PRIVATE"), "Initial selection");
        var binder = new WebDataBinder(form, "courseForm");
        controller.bindCourseForm(binder);
        binder.bind(new MutablePropertyValues(Map.of("publicationStatus", "PUBLIC", "id", "999")));
        check(form.getPublicationStatus().equals("PUBLIC"), "Status binding");
        check(Arrays.asList(binder.getBindingResult().getSuppressedFields()).contains("id"), "ID binding");
        var result = service.updateCourse(1L, form);
        check(result.fieldErrors().keySet().equals(Set.of("summary", "toolsAndMaterials", "cuttingInstructions")), "Publish validation");
        check(updates[0] == 0 && saved.getPublicationStatus().equals("PRIVATE"), "Invalid publish changed state");
        form.setSummary("summary"); form.setToolsAndMaterials("tools"); form.setCuttingInstructions("cutting");
        check(service.updateCourse(1L, form).fieldErrors().isEmpty(), "Publish valid form");
        check(saved.getPublicationStatus().equals("PUBLIC") && updates[0] == 1, "Publish update");
        form = CourseForm.from(saved);
        check(form.getPublicationStatus().equals("PUBLIC"), "Reload selection");
        form.setPublicationStatus("PRIVATE"); form.setSummary("");
        form.setToolsAndMaterials(""); form.setCuttingInstructions("");
        check(service.updateCourse(1L, form).fieldErrors().isEmpty(), "Unpublish with empty content");
        check(saved.getPublicationStatus().equals("PRIVATE") && updates[0] == 2, "Unpublish update");
        for (String invalid : new String[]{null, "", "UNKNOWN"}) {
            form.setPublicationStatus(invalid);
            check(service.updateCourse(1L, form).fieldErrors().containsKey("publicationStatus"), "Invalid status accepted");
        }
        check(updates[0] == 2, "Invalid status wrote data");
        var config = new org.apache.ibatis.session.Configuration();
        try (var input = Files.newInputStream(Path.of("src/main/resources/mapper/CourseMapper.xml"))) {
            new XMLMapperBuilder(input, config, "mapper/CourseMapper.xml", config.getSqlFragments()).parse();
        }
        var sql = config.getMappedStatement("com.example.taskapp.mapper.CourseMapper.updateCourse")
            .getBoundSql(Map.of("id", 1L, "form", form));
        check(sql.getSql().contains("publication_status = ?"), "Status missing from SQL");
        check(sql.getParameterMappings().stream().anyMatch(p -> p.getProperty().equals("form.publicationStatus")), "Status parameter missing");
        System.out.println("PASS initial selection, binding, publish validation, PRIVATE -> PUBLIC -> PRIVATE, invalid status rejection, mapper SQL");
    }
}
