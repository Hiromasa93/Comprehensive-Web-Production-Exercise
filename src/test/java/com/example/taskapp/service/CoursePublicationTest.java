package com.example.taskapp.service;

import com.example.taskapp.controller.AdminCourseController;
import com.example.taskapp.controller.CourseController;
import com.example.taskapp.mapper.CourseMapper;
import com.example.taskapp.model.CourseForm;
import org.junit.jupiter.api.*;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.context.annotation.*;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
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
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.*;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class CoursePublicationTest {
    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration(excludeName = {
            "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration",
            "org.mybatis.spring.boot.autoconfigure.MybatisAutoConfiguration"})
    @Import({AdminCourseController.class, CourseController.class})
    static class WebConfig { }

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
        jdbc.execute("CREATE TABLE courses (id BIGINT AUTO_INCREMENT PRIMARY KEY, title VARCHAR(1000), summary VARCHAR(4000), tools_and_materials VARCHAR(4000), cutting_instructions VARCHAR(4000), publication_status VARCHAR(20), created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)");
        jdbc.update("INSERT INTO courses(id,title,summary,tools_and_materials,cutting_instructions,publication_status,created_at) VALUES(1,?,?,?,?,?,TIMESTAMP '2026-01-01 00:00:00')", "講座", "概要", "革\n道具", "裁断", "PRIVATE");
        jdbc.update("INSERT INTO courses(id,title,summary,tools_and_materials,cutting_instructions,publication_status,created_at) VALUES(2,?,?,?,?,?,TIMESTAMP '2026-01-02 00:00:00')", "下書き", "", "　", null, "PRIVATE");
    }
    @AfterEach void close() { context.close(); }

    CourseForm saved(long id) { return CourseForm.from(service.findCourseForEdit(id)); }
    String status(long id) { return service.findCourseForEdit(id).getPublicationStatus(); }

    @Test void publishingChangesOnlyStateAndMakesSavedContentPublic() {
        jdbc.update("UPDATE courses SET updated_at=TIMESTAMP '2020-01-01 00:00:00' WHERE id=1");
        var before = jdbc.queryForMap("SELECT * FROM courses WHERE id=1");
        var result = service.changePublicationStatus(1L, "PUBLIC", saved(1));
        assertNull(result.errorMessage());
        assertEquals("PUBLIC", status(1));
        assertEquals(List.of(1L), service.findPublicCourses().stream().map(c -> c.getId()).toList());
        assertEquals("革\n道具", service.findPublicCourseById(1L).getToolsAndMaterials());
        var after = jdbc.queryForMap("SELECT * FROM courses WHERE id=1");
        assertNotEquals(before.get("UPDATED_AT"), after.get("UPDATED_AT"));
        for (var column : List.of("TITLE", "SUMMARY", "TOOLS_AND_MATERIALS", "CUTTING_INSTRUCTIONS", "CREATED_AT")) {
            assertEquals(before.get(column), after.get(column), column);
        }
    }

    @Test void unpublishingSavedContentRestoresPublic404() {
        service.changePublicationStatus(1L, "PUBLIC", saved(1));
        assertNull(service.changePublicationStatus(1L, "PRIVATE", saved(1)).errorMessage());
        assertEquals("PRIVATE", status(1));
        assertTrue(service.findPublicCourses().isEmpty());
        assertNull(service.findPublicCourseById(1L));
        assertEquals("講座", saved(1).getTitle());
        var controller = new CourseController(service);
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> controller.showPublicCourse(1L, new ExtendedModelMap())).getStatusCode().value());
    }

    @Test void unpublishingDoesNotRequireMissingSavedFieldsToBeFilled() {
        jdbc.update("UPDATE courses SET publication_status='PUBLIC' WHERE id=2");
        assertNull(service.changePublicationStatus(2L, "PRIVATE", saved(2)).errorMessage());
        assertEquals("PRIVATE", status(2));
        assertEquals("", saved(2).getSummary());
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

    @Test void publishingBlocksAndRetainsUnsavedChangesInEachField() {
        var before = jdbc.queryForMap("SELECT * FROM courses WHERE id=1");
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
            assertEquals(before, jdbc.queryForMap("SELECT * FROM courses WHERE id=1"));
            assertEquals("未保存", new org.springframework.beans.BeanWrapperImpl(form).getPropertyValue(field));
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

    @Test void zeroDeletedRowsRequireCheckingTheCurrentState() {
        for (String state : List.of("PUBLIC", "PRIVATE", "MISSING")) {
            var initial = service.findCourseForEdit(1L);
            var current = service.findCourseForEdit(1L);
            current.setPublicationStatus(state);
            var mapper = (CourseMapper) java.lang.reflect.Proxy.newProxyInstance(
                    CourseMapper.class.getClassLoader(), new Class<?>[]{CourseMapper.class},
                    new java.lang.reflect.InvocationHandler() {
                        boolean attempted;
                        public Object invoke(Object proxy, java.lang.reflect.Method method, Object[] args) {
                            return switch (method.getName()) {
                                case "findCourseByIdForUpdate" -> !attempted ? initial :
                                        ("MISSING".equals(state) ? null : current);
                                case "deletePrivateCourse" -> {
                                    attempted = true;
                                    yield 0;
                                }
                                default -> throw new AssertionError(method);
                            };
                        }
                    });
            var expected = switch (state) {
                case "PUBLIC" -> CourseService.DeleteResult.PUBLIC;
                case "MISSING" -> CourseService.DeleteResult.NOT_FOUND;
                default -> CourseService.DeleteResult.FAILED;
            };
            assertEquals(expected, new CourseService(mapper).deleteCourse(1L));
        }
    }

    @Test void deletionUsesSavedTitleAndRejectsPublicationAfterOpeningEdit() throws Exception {
        try (var web = startWeb()) {
            String list = "http://localhost:" + ((WebServerApplicationContext) web).getWebServer().getPort()
                    + "/admin/courses";
            var client = HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL)).build();
            String edit = list + "/1/edit";
            var page = get(client, edit).body();
            assertTrue(page.contains("<dialog"));
            assertTrue(page.contains("キャンセル</button>"));
            assertTrue(page.contains("削除する</button>"));
            assertTrue(page.contains("name=\"_method\" value=\"DELETE\""));
            var invalid = post(client, list + "/1", Map.of("_method", "PATCH", "title", "", "summary", "入力途中"));
            assertTrue(invalid.body().contains("<strong>講座</strong>"));
            assertTrue(invalid.body().contains("入力途中"));

            service.changePublicationStatus(1L, "PUBLIC", saved(1));
            assertEquals(0, context.getBean(CourseMapper.class).deletePrivateCourse(1L));
            var delete = Map.of("_method", "DELETE", "publicationStatus", "PRIVATE");
            var blocked = post(client, list + "/1", delete);
            assertEquals(302, blocked.statusCode());
            var published = get(client, edit).body();
            assertTrue(published.contains("公開中の講座は削除できません"));
            assertFalse(published.contains("delete-course"));
            assertEquals("PUBLIC", status(1));

            var success = post(client, list + "/2", delete);
            assertEquals(302, success.statusCode());
            assertEquals("/admin/courses", success.headers().firstValue("Location").orElseThrow().split(";")[0]);
            assertTrue(get(client, list).body().contains("講座を削除しました。"));
            assertEquals(404, get(client, list + "/2/edit").statusCode());
            assertEquals("PUBLIC", status(1));
            assertEquals(302, post(client, list + "/2", delete).statusCode());
            var missing = get(client, list).body();
            assertTrue(missing.contains("削除対象の講座が見つかりません"));
            assertFalse(missing.contains("講座を削除しました。"));
        }
    }

    @Test void newCourseConfirmationAndRegistration() throws Exception {
        try (var web = startWeb()) {
            String base = "http://localhost:" + ((WebServerApplicationContext) web).getWebServer().getPort();
            String list = base + "/admin/courses";
            var client = HttpClient.newHttpClient();
            assertTrue(get(client, list + "/new").body().contains("確認する</button>"));
            var values = new HashMap<>(Map.of("title", "新規テスト革小物", "summary", "手縫い入門",
                    "toolsAndMaterials", "針\n麻糸", "cuttingInstructions", "型紙に沿って切る"));
            var page = post(client, list + "/confirm", values).body();
            assertTrue(page.contains("下書き登録する</button>"));
            assertTrue(page.contains("書き直す</button>"));
            assertTrue(page.contains("formaction=\"/admin/courses/new\""));
            assertEquals(2, service.findAllCourses().size());
            var rewrite = post(client, list + "/new", values).body();
            for (String value : values.values()) {
                assertTrue(page.contains("<dd>" + value + "</dd>"));
                assertTrue(rewrite.contains(value));
            }
            assertTrue(rewrite.contains("確認する</button>"));
            assertEquals(2, service.findAllCourses().size());

            for (String path : List.of("/confirm", "")) {
                for (String blank : List.of("", " ", "　", "\r\n", " 　\n")) {
                    values.put("title", blank);
                    var invalid = post(client, list + path, values).body();
                    assertTrue(invalid.contains("id=\"title-error\""));
                    assertTrue(invalid.contains("講座名を入力してください。"));
                    assertTrue(invalid.contains("手縫い入門"));
                }
            }
            assertEquals(2, service.findAllCourses().size());

            String title = "新規テスト名刺入れ";
            var draft = Map.of("title", title);
            var confirm = post(client, list + "/confirm", draft).body();
            assertEquals(3, confirm.split(">未入力</dd>", -1).length - 1);
            assertEquals(2, service.findAllCourses().size());
            var savedDraft = post(client, list, Map.of("title", title, "summary", "　\n ", "publicationStatus", "PUBLIC"));
            assertEquals(302, savedDraft.statusCode());
            assertEquals("/admin/courses", savedDraft.headers().firstValue("Location").orElseThrow().split(";")[0]);
            assertEquals(3, service.findAllCourses().size());
            long id = jdbc.queryForObject("SELECT id FROM courses WHERE title=? AND created_at IS NOT NULL", Long.class, title);
            assertEquals("PRIVATE", status(id));
            assertEquals("", saved(id).getSummary());
            assertEquals("", saved(id).getToolsAndMaterials());
            assertEquals("", saved(id).getCuttingInstructions());
            assertTrue(get(client, list).body().contains(title));
            assertFalse(get(client, base + "/courses").body().contains(title));
            assertEquals(404, get(client, base + "/courses/" + id).statusCode());

            jdbc.execute("ALTER TABLE courses ADD CONSTRAINT simulate_failure CHECK (title <> '登録失敗テスト')");
            values.put("title", "登録失敗テスト");
            var failure = post(client, list, values).body();
            assertTrue(failure.contains("再試行してください"));
            for (String value : values.values()) assertTrue(failure.contains(value));
            assertEquals(3, service.findAllCourses().size());
        }
    }

    @Test void privateEditPreviewRewriteAndSave() throws Exception {
        try (var web = startWeb()) {
            String url = "http://localhost:" + ((WebServerApplicationContext) web).getWebServer().getPort()
                    + "/admin/courses/1";
            var client = HttpClient.newHttpClient();
            assertTrue(get(client, url + "/edit").body().contains("確認する</button>"));
            var before = jdbc.queryForMap("SELECT * FROM courses WHERE id=1");
            var fields = Map.of("title", "編集テスト財布", "summary", "新しい概要",
                    "toolsAndMaterials", "針\n麻糸", "cuttingInstructions", "型紙で裁断");
            var input = new HashMap<>(fields);
            input.put("_method", "PATCH");
            var preview = post(client, url, input).body();
            assertTrue(preview.contains("value=\"save\">保存する"));
            assertTrue(preview.contains("value=\"rewrite\">書き直す"));
            assertEquals(before, jdbc.queryForMap("SELECT * FROM courses WHERE id=1"));
            input.put("action", "rewrite");
            var edit = post(client, url, input).body();
            assertTrue(edit.contains("action=\"/admin/courses/1\""));
            for (String value : fields.values()) {
                assertTrue(preview.contains("<dd>" + value + "</dd>"));
                assertTrue(edit.contains(value));
            }
            assertEquals(before, jdbc.queryForMap("SELECT * FROM courses WHERE id=1"));
            input.remove("action");
            input.put("publicationStatus", "PUBLIC");
            input.put("summary", "　\n ");
            input.put("toolsAndMaterials", "");
            input.put("cuttingInstructions", " ");
            assertEquals(3, post(client, url, input).body().split(">未入力</dd>", -1).length - 1);
            assertEquals(before, jdbc.queryForMap("SELECT * FROM courses WHERE id=1"));
            input.put("action", "save");
            var result = post(client, url, input);
            assertEquals(302, result.statusCode());
            assertEquals("/admin/courses/1/edit", result.headers().firstValue("Location").orElseThrow().split(";")[0]);
            assertEquals("PRIVATE", status(1));
            assertEquals("編集テスト財布", saved(1).getTitle());
            assertEquals("", saved(1).getSummary());
            assertEquals("", saved(1).getToolsAndMaterials());
            assertEquals("", saved(1).getCuttingInstructions());
            assertNull(service.findPublicCourseById(1L));
        }
    }

    @Test void editRechecksPublicationAndPreservesPublicCourseOnFailure() throws Exception {
        try (var web = startWeb()) {
            String base = "http://localhost:" + ((WebServerApplicationContext) web).getWebServer().getPort();
            String url = base + "/admin/courses/1";
            String detail = base + "/courses/1";
            var client = HttpClient.newHttpClient();
            var input = new HashMap<>(Map.of("_method", "PATCH", "title", "編集テスト革小物",
                    "summary", "　\r\n ", "toolsAndMaterials", "革包丁", "cuttingInstructions", "直線に切る",
                    "publicationStatus", "PRIVATE"));
            assertTrue(post(client, url, input).body().contains("編集確認"));
            service.changePublicationStatus(1L, "PUBLIC", saved(1));
            var before = jdbc.queryForMap("SELECT * FROM courses WHERE id=1");
            input.put("action", "save");
            var invalid = post(client, url, input).body();
            assertTrue(invalid.contains("id=\"summary-error\""));
            assertTrue(invalid.contains("編集テスト革小物"));
            input.remove("action");
            input.put("summary", "");
            assertTrue(post(client, url, input).body().contains("概要を入力してください。"));
            assertEquals(before, jdbc.queryForMap("SELECT * FROM courses WHERE id=1"));
            assertTrue(get(client, detail).body().contains(saved(1).getSummary()));
            var blank = Map.of("_method", "PATCH", "title", "　", "summary", " ",
                    "toolsAndMaterials", "\n", "cuttingInstructions", "　 \r\n");
            var errors = post(client, url, blank).body();
            for (String field : List.of("title", "summary", "tools", "cutting")) {
                assertTrue(errors.contains("id=\"" + field + "-error\""));
            }
            input.put("summary", "変更後の公開テスト概要");
            assertTrue(post(client, url, input).body().contains("<dd>変更後の公開テスト概要</dd>"));
            assertEquals(before, jdbc.queryForMap("SELECT * FROM courses WHERE id=1"));
            input.put("action", "save");
            assertEquals(302, post(client, url, input).statusCode());
            assertEquals("PUBLIC", status(1));
            assertTrue(get(client, detail).body().contains(input.get("summary")));
            assertTrue(get(client, base + "/courses").body().contains(input.get("summary")));

            var after = jdbc.queryForMap("SELECT * FROM courses WHERE id=1");
            jdbc.execute("ALTER TABLE courses ADD CONSTRAINT simulate_failure CHECK (title <> '編集失敗テスト')");
            input.put("title", "編集失敗テスト");
            var failure = post(client, url, input).body();
            assertTrue(failure.contains("再試行してください"));
            assertTrue(failure.contains("編集失敗テスト"));
            assertTrue(failure.contains("公開中</span>"));
            assertEquals(after, jdbc.queryForMap("SELECT * FROM courses WHERE id=1"));
        }
    }

    private org.springframework.context.ConfigurableApplicationContext startWeb() {
        return new SpringApplicationBuilder(WebConfig.class).parent(context)
                .properties(Map.of("server.port", "0", "spring.mvc.hiddenmethod.filter.enabled", "true",
                        "spring.config.location", "optional:classpath:/publication-http-test.properties",
                        "spring.main.banner-mode", "off", "logging.level.root", "WARN"))
                .run("--logging.level.root=WARN", "--debug=false");
    }

    @Test void publicationReadFailureIsDistinctFromMissingFields() throws Exception {
        try (var web = startWeb()) {
            String url = "http://localhost:" + ((WebServerApplicationContext) web).getWebServer().getPort()
                    + "/admin/courses/1";
            jdbc.execute("ALTER TABLE courses RENAME TO unavailable_courses");
            var page = post(HttpClient.newHttpClient(), url, Map.of("_method", "PATCH",
                    "action", "confirmPublication", "targetPublicationStatus", "PUBLIC", "title", "入力中")).body();
            assertTrue(page.contains("公開状態を取得できませんでした"));
            assertTrue(page.contains("入力中"));
            assertFalse(page.contains("id=\"publication-dialog\""));
            assertFalse(page.contains("id=\"summary-error\""));
        }
    }

    @Test void publicationChecksSavedSummaryBeforeDialogAndAgainAfterConcurrentEdit() throws Exception {
        try (var web = startWeb()) {
            String url = "http://localhost:" + ((WebServerApplicationContext) web).getWebServer().getPort()
                    + "/admin/courses/1";
            var client = HttpClient.newHttpClient();
            var values = new HashMap<>(Map.of("_method", "PATCH", "action", "confirmPublication",
                    "targetPublicationStatus", "PUBLIC", "title", "講座", "summary", "概要",
                    "toolsAndMaterials", "革\n道具", "cuttingInstructions", "裁断"));
            var before = jdbc.queryForMap("SELECT * FROM courses WHERE id=1");
            var dialog = post(client, url, values).body();
            assertTrue(dialog.contains("id=\"publication-dialog\""));
            assertTrue(dialog.contains("this.closest('dialog').close()"));
            assertEquals(before, jdbc.queryForMap("SELECT * FROM courses WHERE id=1"));

            var otherTab = saved(1);
            otherTab.setSummary("");
            assertTrue(service.updateCourse(1L, otherTab).fieldErrors().isEmpty());
            var changed = jdbc.queryForMap("SELECT * FROM courses WHERE id=1");
            values.put("action", "publication");
            var rejected = post(client, url, values).body();
            assertTrue(rejected.contains("id=\"summary-error\""));
            assertFalse(rejected.contains("id=\"publication-dialog\""));
            assertEquals(changed, jdbc.queryForMap("SELECT * FROM courses WHERE id=1"));

            values.put("action", "confirmPublication");
            for (String blank : Arrays.asList(null, "", " ", "　", "\n", "　 \r\n")) {
                jdbc.update("UPDATE courses SET summary=? WHERE id=1", blank);
                values.put("summary", Objects.toString(blank, ""));
                var row = jdbc.queryForMap("SELECT * FROM courses WHERE id=1");
                var page = post(client, url, values).body();
                assertTrue(page.contains("id=\"summary-error\""));
                assertFalse(page.contains("id=\"tools-error\""));
                assertFalse(page.contains("id=\"publication-dialog\""));
                assertEquals(row, jdbc.queryForMap("SELECT * FROM courses WHERE id=1"));
            }
        }
    }

    @Test void publicationFormRoutesToToggleAndUpdatesPublicPagesOverHttp() throws Exception {
        try (var web = startWeb()) {
            String base = "http://localhost:" + ((WebServerApplicationContext) web).getWebServer().getPort();
            var cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
            var client = HttpClient.newBuilder().cookieHandler(cookies).followRedirects(HttpClient.Redirect.NEVER).build();
            var edit = get(client, base + "/admin/courses/1/edit");
            assertEquals(200, edit.statusCode());
            assertTrue(edit.body().contains("form=\"course-edit-form\" name=\"action\" value=\"confirmPublication\""));
            assertFalse(edit.body().contains("id=\"publication-dialog\""));
            var incomplete = new HashMap<>(Map.of("_method", "PATCH", "action", "confirmPublication",
                    "targetPublicationStatus", "PUBLIC", "title", "下書き", "toolsAndMaterials", "　"));
            var beforeIncomplete = jdbc.queryForMap("SELECT * FROM courses WHERE id=2");
            var errors = post(client, base + "/admin/courses/2", incomplete).body();
            assertFalse(errors.contains("id=\"publication-dialog\""));
            for (String field : List.of("summary", "tools", "cutting")) {
                assertTrue(errors.contains("id=\"" + field + "-error\""));
            }
            assertEquals(beforeIncomplete, jdbc.queryForMap("SELECT * FROM courses WHERE id=2"));
            incomplete.put("summary", "未保存の入力");
            var unsaved = post(client, base + "/admin/courses/2", incomplete).body();
            assertTrue(unsaved.contains("先に保存するか、変更を取り消してください"));
            assertTrue(unsaved.contains("未保存の入力"));
            assertFalse(unsaved.contains("id=\"tools-error\""));
            assertFalse(unsaved.contains("id=\"publication-dialog\""));
            assertEquals(beforeIncomplete, jdbc.queryForMap("SELECT * FROM courses WHERE id=2"));
            incomplete.remove("summary");
            incomplete.put("action", "publication");
            var missing = post(client, base + "/admin/courses/2", incomplete).body();
            assertTrue(missing.contains("id=\"summary-error\""));
            assertFalse(missing.contains("id=\"publication-dialog\""));
            assertEquals(beforeIncomplete, jdbc.queryForMap("SELECT * FROM courses WHERE id=2"));
            assertEquals("PRIVATE", status(2));
            var values = new LinkedHashMap<>(Map.of("_method", "PATCH", "action", "publication",
                    "targetPublicationStatus", "PUBLIC", "publicationStatus", "PRIVATE",
                    "title", "講座", "summary", "未保存の概要", "toolsAndMaterials", "革\r\n道具", "cuttingInstructions", "裁断"));
            var beforePublish = jdbc.queryForMap("SELECT * FROM courses WHERE id=1");
            values.put("action", "confirmPublication");
            var blocked = post(client, base + "/admin/courses/1", values).body();
            assertFalse(blocked.contains("id=\"publication-dialog\""));
            assertTrue(blocked.contains("先に保存するか、変更を取り消してください"));
            assertTrue(blocked.contains("未保存の概要"));
            values.put("action", "publication");
            var dirty = post(client, base + "/admin/courses/1", values);
            assertEquals(200, dirty.statusCode());
            assertTrue(dirty.body().contains("先に保存するか、変更を取り消してください"));
            assertTrue(dirty.body().contains("未保存の概要"));
            assertEquals("PRIVATE", status(1));

            values.put("summary", "概要");
            values.put("action", "confirmPublication");
            var publishDialog = post(client, base + "/admin/courses/1", values).body();
            assertTrue(publishDialog.contains("getElementById('publication-dialog').showModal()"));
            assertTrue(publishDialog.contains("<strong>公開中</strong>"));
            assertTrue(publishDialog.contains("value=\"publication\" formnovalidate>変更する"));
            assertEquals(beforePublish, jdbc.queryForMap("SELECT * FROM courses WHERE id=1"));
            values.put("action", "publication");
            var published = post(client, base + "/admin/courses/1", values);
            assertEquals(302, published.statusCode());
            assertEquals("/admin/courses/1/edit", published.headers().firstValue("Location").orElseThrow().split(";")[0]);
            var afterPublish = get(client, base + "/admin/courses/1/edit");
            assertTrue(afterPublish.body().contains("講座を公開しました。"));
            assertTrue(afterPublish.body().contains("非公開にする</button>"));
            assertEquals("PUBLIC", status(1));
            assertTrue(get(client, base + "/courses").body().contains("href=\"/courses/1\""));
            assertEquals(200, get(client, base + "/courses/1").statusCode());

            values.put("targetPublicationStatus", "PRIVATE");
            values.put("publicationStatus", "PUBLIC");
            var beforeUnpublish = jdbc.queryForMap("SELECT * FROM courses WHERE id=1");
            values.put("title", "");
            values.put("summary", "未保存の概要");
            values.put("toolsAndMaterials", "未保存の道具");
            values.put("cuttingInstructions", "未保存の裁断工程");
            values.put("action", "confirmPublication");
            var unpublishDialog = post(client, base + "/admin/courses/1", values).body();
            assertTrue(unpublishDialog.contains("<strong>講座</strong>"));
            assertTrue(unpublishDialog.contains("<strong>非公開</strong>"));
            assertTrue(unpublishDialog.contains("未保存の概要"));
            assertTrue(unpublishDialog.contains("キャンセル</button>"));
            assertEquals(beforeUnpublish, jdbc.queryForMap("SELECT * FROM courses WHERE id=1"));
            values.put("action", "publication");
            assertEquals(302, post(client, base + "/admin/courses/1", values).statusCode());
            var afterUnpublish = get(client, base + "/admin/courses/1/edit");
            assertTrue(afterUnpublish.body().contains("講座を非公開にしました。"));
            assertTrue(afterUnpublish.body().contains("公開する</button>"));
            assertEquals("PRIVATE", status(1));
            var after = jdbc.queryForMap("SELECT * FROM courses WHERE id=1");
            for (String column : List.of("TITLE", "SUMMARY", "TOOLS_AND_MATERIALS", "CUTTING_INSTRUCTIONS")) {
                assertEquals(beforeUnpublish.get(column), after.get(column), column);
            }
            assertFalse(afterUnpublish.body().contains("未保存の概要"));
            assertFalse(get(client, base + "/courses").body().contains("href=\"/courses/1\""));
            var hiddenDetail = get(client, base + "/courses/1");
            assertEquals(404, hiddenDetail.statusCode());
            assertTrue(hiddenDetail.body().contains("講座が見つかりません"));
        }
    }

    private static HttpResponse<String> get(HttpClient client, String url) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(url)).header("Accept", "text/html").GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private static HttpResponse<String> post(HttpClient client, String url, Map<String, String> values) throws Exception {
        String body = values.entrySet().stream().map(e -> URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8)
                + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8)).collect(java.util.stream.Collectors.joining("&"));
        return client.send(HttpRequest.newBuilder(URI.create(url)).header("Accept", "text/html")
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }
}
