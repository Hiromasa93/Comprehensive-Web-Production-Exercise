package com.example.taskapp.service;

import com.example.taskapp.controller.AdminCourseController;
import com.example.taskapp.controller.CourseController;
import com.example.taskapp.mapper.CourseMapper;
import com.example.taskapp.model.CourseForm;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.aopalliance.intercept.MethodInterceptor;
import org.springframework.aop.framework.ProxyFactory;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.context.annotation.*;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.DefaultTransactionStatus;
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
                () -> controller.showPublicCourse("1", new ExtendedModelMap(), null)).getStatusCode().value());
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

    enum DeleteCase { PRIVATE, PUBLIC, MISSING, READ_ERROR, DELETE_ERROR, RECHECK_ERROR, UNKNOWN }

    static class DeleteProbe {
        volatile DeleteCase scenario;
        volatile int reads;
        volatile int deletes;
        volatile int deletedRows;
    }

    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    static class DeleteConfig {
        @Bean DeleteProbe deleteProbe() { return new DeleteProbe(); }

        @Bean @Primary CourseService deletionService(CourseMapper mapper, DeleteProbe probe) {
            var factory = new ProxyFactory(mapper);
            factory.addAdvice((MethodInterceptor) call -> {
                switch (call.getMethod().getName()) {
                    case "findCourseByIdForUpdate" -> {
                        probe.reads++;
                        if (probe.scenario == DeleteCase.READ_ERROR ||
                                (probe.reads == 2 && probe.scenario == DeleteCase.RECHECK_ERROR)) {
                            throw new CannotGetJdbcConnectionException("simulated read failure");
                        }
                        // 初回だけ旧状態を模擬し、0件後の再取得と遷移先はH2の現状を使う。
                        if (probe.reads == 1 && (probe.scenario == DeleteCase.PUBLIC ||
                                probe.scenario == DeleteCase.MISSING)) {
                            var initial = new com.example.taskapp.model.AdminCourseDetail();
                            initial.setPublicationStatus("PRIVATE");
                            return initial;
                        }
                    }
                    case "deletePrivateCourse" -> {
                        probe.deletes++;
                        if (probe.scenario == DeleteCase.DELETE_ERROR) {
                            // 実際にH2で1行削除した後に例外を発生させ、ロールバックを検証する。
                            probe.deletedRows = (int) call.proceed();
                            throw new org.springframework.dao.DataAccessResourceFailureException("simulated failure");
                        }
                        return 0;
                    }
                }
                return call.proceed();
            });
            return new CourseService((CourseMapper) factory.getProxy());
        }
    }

    @ParameterizedTest
    @EnumSource(DeleteCase.class)
    void deleteFailureRedirectsByConfirmedState(DeleteCase scenario) throws Exception {
        if (scenario == DeleteCase.PUBLIC || scenario == DeleteCase.UNKNOWN) {
            jdbc.update("UPDATE courses SET publication_status=? WHERE id=1", scenario.name());
        } else if (scenario == DeleteCase.MISSING) {
            jdbc.update("DELETE FROM courses WHERE id=1");
        }
        var before = jdbc.queryForList("SELECT * FROM courses ORDER BY id");
        try (var web = startWeb(DeleteConfig.class)) {
            var probe = web.getBean(DeleteProbe.class);
            probe.scenario = scenario;
            var client = HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL)).build();
            String base = "http://localhost:" + ((WebServerApplicationContext) web).getWebServer().getPort();
            String list = "/admin/courses";
            var response = post(client, base + list + "/1", Map.of("_method", "DELETE"));
            assertEquals(302, response.statusCode());
            String destination = response.headers().firstValue("Location").orElseThrow().split(";")[0];
            boolean edit = scenario == DeleteCase.PRIVATE || scenario == DeleteCase.PUBLIC;
            assertEquals(edit ? list + "/1/edit" : list, destination);
            var page = get(client, base + destination);
            assertEquals(200, page.statusCode());
            String body = page.body();
            assertTrue(body.contains(edit ? "<h1>登録内容の確認・編集</h1>" : "<h1>講座管理</h1>"));
            assertFalse(body.contains("講座を削除しました。"));
            assertEquals(scenario == DeleteCase.MISSING, body.contains("削除対象の講座が見つかりません。"));
            switch (scenario) {
                case PRIVATE -> {
                    assertTrue(body.contains("講座を削除できませんでした。時間をおいて再試行してください。"));
                    for (String value : List.of("value=\"講座\"", ">概要</textarea>", "革\n道具", ">裁断</textarea>",
                            ">非公開</span>", "id=\"delete-course\"", "action=\"/admin/courses/1\"")) {
                        assertTrue(body.contains(value), value);
                    }
                }
                case PUBLIC -> {
                    assertTrue(body.contains("公開中の講座は削除できません。先に非公開にしてください。"));
                    assertTrue(body.contains(">公開中</span>"));
                    assertFalse(body.contains("id=\"delete-course\""));
                }
                case MISSING -> assertFalse(body.contains("/admin/courses/1/edit"));
                default -> {
                    assertTrue(body.contains("削除結果を確認できませんでした。講座一覧で現在の状態を確認してください。"));
                    assertFalse(body.contains("講座を削除できませんでした。"));
                }
            }
            assertEquals(scenario == DeleteCase.READ_ERROR || scenario == DeleteCase.UNKNOWN ? 0 : 1, probe.deletes);
            assertEquals(switch (scenario) {
                case PRIVATE, PUBLIC, MISSING, RECHECK_ERROR -> 2;
                default -> 1;
            }, probe.reads);
            if (scenario == DeleteCase.DELETE_ERROR) assertEquals(1, probe.deletedRows);
            assertEquals(before, jdbc.queryForList("SELECT * FROM courses ORDER BY id"));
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
            assertTrue(page.contains("削除を確定すると、編集中の未保存の変更は失われます。"));
            assertTrue(page.contains("name=\"_method\" value=\"DELETE\""));
            var invalid = post(client, list + "/1", Map.of("_method", "PATCH", "title", "", "summary", "入力途中"));
            assertTrue(invalid.body().contains("<strong>講座</strong>"));
            assertTrue(invalid.body().contains("入力途中"));

            service.changePublicationStatus(1L, "PUBLIC", saved(1));
            var publishedRow = jdbc.queryForMap("SELECT * FROM courses WHERE id=1");
            assertEquals("PUBLIC", publishedRow.get("PUBLICATION_STATUS"));
            assertEquals(0, context.getBean(CourseMapper.class).deletePrivateCourse(1L));
            var delete = Map.of("_method", "DELETE", "publicationStatus", "PRIVATE");
            var blocked = post(client, list + "/1", delete);
            assertEquals(302, blocked.statusCode());
            var published = get(client, edit).body();
            assertTrue(published.contains("公開中の講座は削除できません。先に非公開にしてください。"));
            assertEquals(publishedRow, jdbc.queryForMap("SELECT * FROM courses WHERE id=1"));
            System.out.println("A13 unchanged after DELETE " + publishedRow);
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

    static class SaveProbe {
        int reported;
        boolean execute;
        int actual;
        int calls;
        boolean uncertain;
    }

    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    static class SaveConfig {
        @Bean SaveProbe saveProbe() { return new SaveProbe(); }

        @Bean @Primary CourseService savingService(CourseMapper mapper, SaveProbe probe) {
            var factory = new ProxyFactory(mapper);
            factory.addAdvice((MethodInterceptor) call -> {
                String name = call.getMethod().getName();
                if (!name.equals("insertDraft") && !name.equals("updateCourse")) return call.proceed();
                probe.calls++;
                if (probe.uncertain) {
                    throw new org.springframework.transaction.TransactionSystemException("simulated uncertainty");
                }
                if (probe.execute) probe.actual = (int) call.proceed();
                return probe.reported;
            });
            return new CourseService((CourseMapper) factory.getProxy());
        }
    }

    enum SaveCase {
        INSERT_ZERO, INSERT_TWO, INSERT_ROLLBACK, INSERT_UNKNOWN,
        UPDATE_ZERO, UPDATE_TWO, UPDATE_ROLLBACK, UPDATE_UNKNOWN
    }

    @ParameterizedTest
    @EnumSource(SaveCase.class)
    void failedSaveRetainsInputAndRollsBack(SaveCase scenario) throws Exception {
        var before = jdbc.queryForList("SELECT * FROM courses ORDER BY id");
        try (var web = startWeb(SaveConfig.class)) {
            var probe = web.getBean(SaveProbe.class);
            boolean insert = scenario.name().startsWith("INSERT");
            probe.execute = scenario.name().endsWith("ROLLBACK");
            probe.reported = scenario.name().endsWith("TWO") ? 2 : 0;
            probe.uncertain = scenario.name().endsWith("UNKNOWN");
            String base = "http://localhost:" + ((WebServerApplicationContext) web).getWebServer().getPort();
            var fields = new HashMap<>(Map.of("title", "保存確認用", "summary", "　  　",
                    "toolsAndMaterials", "専用の革包丁", "cuttingInstructions", "線に沿って裁断"));
            if (!insert) {
                fields.put("_method", "PATCH");
                fields.put("action", "save");
            }
            var response = post(HttpClient.newHttpClient(), base + "/admin/courses" + (insert ? "" : "/1"), fields);
            assertEquals(200, response.statusCode());
            String body = response.body();
            assertTrue(body.contains(insert ? "/admin/courses/confirm" : "/admin/courses/1"));
            for (String field : List.of("title", "summary", "toolsAndMaterials", "cuttingInstructions")) {
                assertTrue(body.contains(fields.get(field)), field);
            }
            assertTrue(body.contains(probe.uncertain ? "結果を確認できませんでした" : "保存できませんでした。時間をおいて再試行"));
            assertFalse(body.contains("下書きを登録しました。"));
            assertFalse(body.contains("保存しました。"));
            assertFalse(body.contains("Exception"));
            assertEquals(1, probe.calls);
            assertEquals(probe.execute ? 1 : 0, probe.actual);
            // HTTP処理の終了後、DriverManagerDataSourceの別接続で全列を確認する。
            assertEquals(before, jdbc.queryForList("SELECT * FROM courses ORDER BY id"));
        }
    }

    @Test void sameValuesStillExecuteUpdateAndAcceptOneOrZero() throws Exception {
        try (var web = startWeb(SaveConfig.class)) {
            var probe = web.getBean(SaveProbe.class);
            String url = "http://localhost:" + ((WebServerApplicationContext) web).getWebServer().getPort()
                    + "/admin/courses/1";
            var input = new HashMap<>(Map.of("_method", "PATCH", "action", "save", "title", "講座",
                    "summary", "概要", "toolsAndMaterials", "革\n道具", "cuttingInstructions", "裁断"));
            var client = HttpClient.newHttpClient();
            probe.execute = true;
            probe.reported = 1;
            assertEquals(302, post(client, url, input).statusCode());
            assertEquals(1, probe.actual);
            probe.execute = false;
            probe.reported = 0;
            assertEquals(302, post(client, url, input).statusCode());
            jdbc.update("UPDATE courses SET summary='' WHERE id=1");
            input.put("summary", "　 \n");
            assertEquals(302, post(client, url, input).statusCode());
            assertEquals(3, probe.calls);
            assertEquals("", saved(1).getSummary());
        }
    }

    @Test void zeroRowsRequireExactStorageValues() {
        var mapper = context.getBean(CourseMapper.class);
        var probe = new SaveProbe();
        var saving = new SaveConfig().savingService(mapper, probe);
        jdbc.update("UPDATE courses SET summary=NULL, title='革A🧵', cutting_instructions='革 裁断' WHERE id=1");
        var values = saved(1);
        values.setSummary("");
        assertThrows(org.springframework.dao.IncorrectUpdateSemanticsDataAccessException.class,
                () -> saving.updateCourse(1L, values));
        jdbc.update("UPDATE courses SET summary='' WHERE id=1");
        assertTrue(saving.updateCourse(1L, values).fieldErrors().isEmpty());
        for (String title : List.of(" 革A🧵", "革A🧵 ", "革a🧵", "革Ａ🧵", "革A🪡")) {
            values.setTitle(title);
            assertThrows(org.springframework.dao.IncorrectUpdateSemanticsDataAccessException.class,
                    () -> saving.updateCourse(1L, values));
        }
        values.setTitle("革A🧵");
        values.setToolsAndMaterials("革\r\n道具");
        assertThrows(org.springframework.dao.IncorrectUpdateSemanticsDataAccessException.class,
                () -> saving.updateCourse(1L, values));
        values.setToolsAndMaterials("革\n道具");
        values.setCuttingInstructions("革　裁断");
        assertThrows(org.springframework.dao.IncorrectUpdateSemanticsDataAccessException.class,
                () -> saving.updateCourse(1L, values));
    }

    @Test void deletedAfterEditConfirmationIsNotRecreated() throws Exception {
        try (var web = startWeb()) {
            String url = "http://localhost:" + ((WebServerApplicationContext) web).getWebServer().getPort()
                    + "/admin/courses/1";
            var input = new HashMap<>(Map.of("_method", "PATCH", "title", "削除前の編集"));
            var client = HttpClient.newHttpClient();
            assertTrue(post(client, url, input).body().contains("編集確認"));
            jdbc.update("DELETE FROM courses WHERE id=1");
            input.put("action", "save");
            var result = post(client, url, input);
            assertEquals(404, result.statusCode());
            assertTrue(result.body().contains("講座が見つかりません"));
            assertFalse(result.body().contains("保存しました。"));
            assertEquals(List.of(2L), jdbc.queryForList("SELECT id FROM courses", Long.class));
        }
    }

    @Test void newCourseConfirmationAndRegistration() throws Exception {
        try (var web = startWeb()) {
            String base = "http://localhost:" + ((WebServerApplicationContext) web).getWebServer().getPort();
            String list = base + "/admin/courses";
            var client = HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL)).build();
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
            String registered = get(client, list).body();
            assertTrue(registered.contains(title));
            assertTrue(registered.contains("下書きを登録しました。"));
            assertFalse(get(client, base + "/courses").body().contains(title));
            assertEquals(404, get(client, base + "/courses/" + id).statusCode());

            jdbc.execute("ALTER TABLE courses ADD CONSTRAINT simulate_failure CHECK (title <> '登録失敗テスト')");
            values.put("title", "登録失敗テスト");
            var failure = post(client, list, values).body();
            assertFalse(failure.contains("下書きを登録しました。"));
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

    private org.springframework.context.ConfigurableApplicationContext startWeb(Class<?>... extraConfig) {
        return new SpringApplicationBuilder(WebConfig.class).sources(extraConfig).parent(context)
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

    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    static class PublicationProbeConfig {
        @Bean java.util.concurrent.atomic.AtomicInteger updates() {
            return new java.util.concurrent.atomic.AtomicInteger();
        }

        @Bean @Primary CourseService countedService(CourseMapper mapper, java.util.concurrent.atomic.AtomicInteger updates) {
            var factory = new ProxyFactory(mapper);
            factory.addAdvice((MethodInterceptor) call -> {
                if (call.getMethod().getName().equals("updatePublicationStatus")) updates.incrementAndGet();
                return call.proceed();
            });
            return new CourseService((CourseMapper) factory.getProxy());
        }
    }

    enum PublicationFailure {
        BEGIN, DURING_UPDATE, AFTER_COMMIT, AFTER_COMMIT_AND_READ_FAILURE, DATA_ACCESS
    }

    static class PublicationFailureProbe {
        volatile PublicationFailure failure;
        volatile boolean readsUnavailable;
        volatile int transactionAttempts;
        volatile int updateAttempts;
    }

    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    static class PublicationFailureConfig {
        @Bean PublicationFailureProbe publicationFailureProbe() { return new PublicationFailureProbe(); }

        @Bean DataSourceTransactionManager transactionManager(DataSource dataSource, PublicationFailureProbe probe) {
            return new DataSourceTransactionManager(dataSource) {
                @Override protected void doBegin(Object transaction, TransactionDefinition definition) {
                    probe.transactionAttempts++;
                    if (probe.failure == PublicationFailure.BEGIN) {
                        throw new CannotCreateTransactionException("simulated internal begin error");
                    }
                    super.doBegin(transaction, definition);
                }

                @Override protected void doCommit(DefaultTransactionStatus status) {
                    super.doCommit(status);
                    if (probe.failure == PublicationFailure.AFTER_COMMIT_AND_READ_FAILURE) {
                        probe.readsUnavailable = true;
                    }
                    if (probe.failure == PublicationFailure.AFTER_COMMIT || probe.readsUnavailable) {
                        // H2への確定後に例外を伝え、呼び出し元に結果が届かない状況を模擬する。
                        throw new TransactionSystemException("simulated internal commit error");
                    }
                }
            };
        }

        @Bean @Primary CourseService publicationFailureService(CourseMapper mapper, PublicationFailureProbe probe) {
            var factory = new ProxyFactory(mapper);
            factory.addAdvice((MethodInterceptor) call -> {
                String method = call.getMethod().getName();
                if (probe.readsUnavailable && (method.equals("findCourseById") || method.equals("findAllCourses"))) {
                    throw new CannotGetJdbcConnectionException("simulated internal read error");
                }
                if (!method.equals("updatePublicationStatus")) {
                    return call.proceed();
                }
                probe.updateAttempts++;
                if (probe.failure == PublicationFailure.DATA_ACCESS) {
                    throw new CannotGetJdbcConnectionException("simulated internal update error");
                }
                Object updatedRows = call.proceed();
                if (probe.failure == PublicationFailure.DURING_UPDATE) {
                    throw new TransactionSystemException("simulated internal transaction error");
                }
                return updatedRows;
            });
            return new CourseService((CourseMapper) factory.getProxy());
        }
    }

    @ParameterizedTest
    @EnumSource(value = PublicationFailure.class, names = "DATA_ACCESS", mode = EnumSource.Mode.EXCLUDE)
    void publishWithUnknownResultRequiresReadOnlyRecheck(PublicationFailure failure) throws Exception {
        assertUnknownPublicationResult("PUBLIC", failure);
    }

    @ParameterizedTest
    @EnumSource(value = PublicationFailure.class, names = "DATA_ACCESS", mode = EnumSource.Mode.EXCLUDE)
    void unpublishWithUnknownResultRequiresReadOnlyRecheck(PublicationFailure failure) throws Exception {
        assertUnknownPublicationResult("PRIVATE", failure);
    }

    private void assertUnknownPublicationResult(String target, PublicationFailure failure) throws Exception {
        boolean unpublishing = target.equals("PRIVATE");
        String initial = unpublishing ? "PUBLIC" : "PRIVATE";
        jdbc.update("UPDATE courses SET publication_status=?, updated_at=created_at WHERE id=1", initial);
        var before = jdbc.queryForMap("SELECT * FROM courses WHERE id=1");

        try (var web = startWeb(PublicationFailureConfig.class)) {
            var probe = web.getBean(PublicationFailureProbe.class);
            probe.failure = failure;
            String list = "http://localhost:" + ((WebServerApplicationContext) web).getWebServer().getPort()
                    + "/admin/courses";
            var request = publicationRequest(target, unpublishing);
            request.put("action", "publication");
            var client = HttpClient.newHttpClient();
            var response = post(client, list + "/1", request);
            assertEquals(200, response.statusCode(), "結果不明時も編集画面で案内する");
            String page = response.body().replace("\r\n", "\n");
            assertTrue(page.contains("公開状態の変更結果を確認できませんでした。"));
            assertTrue(page.contains("現在の公開状態をご確認ください。"));
            assertTrue(page.contains("現在の公開状態：<span>取得できません</span>"));
            assertTrue(page.contains("href=\"/admin/courses/1/edit\">再試行</a>"));
            assertTrue(page.contains("href=\"/admin/courses\">管理側の講座一覧に戻る</a>"));
            assertFalse(page.contains(">公開する</button>") || page.contains(">非公開にする</button>")
                    || page.contains("id=\"publication-dialog\"") || page.contains("id=\"delete-course\""));
            assertFalse(page.contains("講座を公開しました。") || page.contains("講座を非公開にしました。")
                    || page.contains("公開状態を変更できませんでした。") || page.contains("simulated internal"));
            if (unpublishing) {
                assertTrue(page.contains("value=\"入力中Ａ\""));
                assertTrue(page.matches("(?s).*<textarea[^>]*id=\"summary\"[^>]*>\\s*</textarea>.*"));
                assertTrue(page.contains("牛革\n定規</textarea>"));
                assertTrue(page.contains("　途中　</textarea>"));
            }

            boolean committed = failure == PublicationFailure.AFTER_COMMIT
                    || failure == PublicationFailure.AFTER_COMMIT_AND_READ_FAILURE;
            String expectedStatus = committed ? target : initial;
            var after = jdbc.queryForMap("SELECT * FROM courses WHERE id=1");
            assertEquals(expectedStatus, after.get("publication_status"));
            if (committed) {
                assertNotEquals(before.get("updated_at"), after.get("updated_at"));
                after.put("publication_status", initial);
                after.put("updated_at", before.get("updated_at"));
            }
            assertEquals(before, after, "内容4項目と登録日時を維持する");

            if (probe.readsUnavailable) {
                var unavailable = get(client, list + "/1/edit");
                assertEquals(200, unavailable.statusCode());
                assertTrue(unavailable.body().contains("講座を取得できませんでした。"));
                assertFalse(unavailable.body().contains("現在の公開状態：") || unavailable.body().contains("simulated internal"));
                assertTrue(get(client, list).body().contains("講座一覧を取得できませんでした。"));
                probe.readsUnavailable = false;
            }
            var refreshed = get(client, list + "/1/edit");
            assertEquals(200, refreshed.statusCode());
            assertTrue(refreshed.body().contains("現在の公開状態：<span>"
                    + (expectedStatus.equals("PUBLIC") ? "公開中" : "非公開") + "</span>"));
            assertTrue(refreshed.body().contains("value=\"講座\""));
            assertFalse(refreshed.body().contains("入力中Ａ"));
            assertEquals(1, probe.transactionAttempts);
            assertEquals(failure == PublicationFailure.BEGIN ? 0 : 1, probe.updateAttempts);
        }
    }

    @Test void publicationDataAccessFailureKeepsExistingRetryGuidance() throws Exception {
        try (var web = startWeb(PublicationFailureConfig.class)) {
            var probe = web.getBean(PublicationFailureProbe.class);
            probe.failure = PublicationFailure.DATA_ACCESS;
            String url = "http://localhost:" + ((WebServerApplicationContext) web).getWebServer().getPort()
                    + "/admin/courses/1";
            var request = publicationRequest("PUBLIC", false);
            request.put("action", "publication");
            var before = jdbc.queryForMap("SELECT * FROM courses WHERE id=1");
            var response = post(HttpClient.newHttpClient(), url, request);
            assertEquals(200, response.statusCode());
            assertTrue(response.body().contains("公開状態を変更できませんでした。時間をおいて再試行してください。"));
            assertTrue(response.body().contains("現在の公開状態：<span>非公開</span>"));
            assertFalse(response.body().contains("公開状態の変更結果を確認できませんでした。")
                    || response.body().contains("講座を公開しました。") || response.body().contains("simulated internal"));
            assertEquals(before, jdbc.queryForMap("SELECT * FROM courses WHERE id=1"));
            assertEquals(1, probe.transactionAttempts);
            assertEquals(1, probe.updateAttempts);
        }
    }

    private Map<String, String> publicationRequest(String target, boolean dirty) {
        return new HashMap<>(Map.of("_method", "PATCH", "action", "confirmPublication",
                "targetPublicationStatus", target, "publicationStatus", target.equals("PUBLIC") ? "PRIVATE" : "PUBLIC",
                "title", dirty ? "入力中Ａ" : "講座", "summary", dirty ? "" : "概要",
                "toolsAndMaterials", dirty ? "牛革\n定規" : "革\n道具", "cuttingInstructions", dirty ? "　途中　" : "裁断"));
    }

    private void assertAlreadyInState(HttpResponse<String> response, String target, boolean dirty) {
        assertEquals(200, response.statusCode());
        String page = response.body().replace("\r\n", "\n");
        boolean published = target.equals("PUBLIC");
        assertTrue(page.contains("role=\"status\">" + (published ? "この講座は既に公開されています。" : "この講座は既に非公開です。")));
        assertFalse(page.contains("講座を公開しました。") || page.contains("講座を非公開にしました。"));
        assertFalse(page.contains("id=\"publication-dialog\"") || page.contains("先に保存するか"));
        assertFalse(page.contains("aria-invalid=\"true\"") || page.contains("公開に必要な項目が不足"));
        assertTrue(page.contains("action=\"/admin/courses/1\""));
        assertTrue(page.contains("現在の公開状態：<span>" + (published ? "公開中" : "非公開") + "</span>"));
        assertTrue(page.contains("name=\"targetPublicationStatus\" value=\"" + (published ? "PRIVATE" : "PUBLIC") + "\""));
        assertTrue(page.contains(published ? ">非公開にする</button>" : ">公開する</button>"));
        assertEquals(!published, page.contains("id=\"delete-course\""));
        if (dirty) {
            assertTrue(page.contains("value=\"入力中Ａ\""));
            assertTrue(page.matches("(?s).*<textarea[^>]*id=\"summary\"[^>]*>\\s*</textarea>.*"));
            assertTrue(page.contains("牛革\n定規</textarea>"));
            assertTrue(page.contains("　途中　</textarea>"));
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"PRIVATE", "PUBLIC"})
    void sameStatusSkipsValidationAndWritesBeforeAndAfterDialog(String target) throws Exception {
        jdbc.update("UPDATE courses SET publication_status=?,summary=NULL WHERE id=1", target);
        var before = jdbc.queryForList("SELECT * FROM courses ORDER BY id");
        try (var web = startWeb(PublicationProbeConfig.class)) {
            String url = "http://localhost:" + ((WebServerApplicationContext) web).getWebServer().getPort() + "/admin/courses/1";
            var client = HttpClient.newHttpClient();
            var request = publicationRequest(target, true);
            assertAlreadyInState(post(client, url, request), target, true);
            request.put("action", "publication");
            assertAlreadyInState(post(client, url, request), target, true);
            assertEquals(0, web.getBean(java.util.concurrent.atomic.AtomicInteger.class).get());
            assertEquals(before, jdbc.queryForList("SELECT * FROM courses ORDER BY id"));
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"PRIVATE", "PUBLIC"})
    void twoTabsAndReplayOnlyChangePublicationOnce(String target) throws Exception {
        boolean unpublish = target.equals("PRIVATE");
        if (unpublish) jdbc.update("UPDATE courses SET publication_status='PUBLIC' WHERE id=1");
        try (var web = startWeb(PublicationProbeConfig.class)) {
            String base = "http://localhost:" + ((WebServerApplicationContext) web).getWebServer().getPort();
            String url = base + "/admin/courses/1";
            var a = HttpClient.newHttpClient();
            var b = HttpClient.newHttpClient();
            var first = publicationRequest(target, false);
            var second = publicationRequest(target, unpublish);
            assertEquals(200, get(a, url + "/edit").statusCode());
            assertEquals(200, get(b, url + "/edit").statusCode());
            assertTrue(post(b, url, second).body().contains("id=\"publication-dialog\""));
            assertTrue(post(a, url, first).body().contains("id=\"publication-dialog\""));
            var updates = web.getBean(java.util.concurrent.atomic.AtomicInteger.class);
            assertEquals(0, updates.get());
            first.put("action", "publication");
            assertEquals(302, post(a, url, first).statusCode());
            assertEquals(1, updates.get());
            var after = jdbc.queryForList("SELECT * FROM courses ORDER BY id");
            second.put("action", "publication");
            assertAlreadyInState(post(b, url, second), target, unpublish);
            assertAlreadyInState(post(a, url, first), target, false);
            if (unpublish) {
                var retry = post(b, url, publicationRequest("PUBLIC", true)).body();
                assertTrue(retry.contains("先に保存するか、変更を取り消してください"));
                assertFalse(retry.contains("id=\"publication-dialog\""));
            }
            var detail = get(b, base + "/courses/1");
            assertEquals(unpublish ? 404 : 200, detail.statusCode());
            assertFalse(detail.body().contains("入力中Ａ"));
            assertEquals(!unpublish, get(b, base + "/courses").body().contains("href=\"/courses/1\""));
            assertEquals(1, updates.get());
            assertEquals(after, jdbc.queryForList("SELECT * FROM courses ORDER BY id"));
        }
    }

    @Test void invalidPublicationRequestsNeverCountAsAlreadyChanged() throws Exception {
        jdbc.update("UPDATE courses SET publication_status='OTHER' WHERE id=2");
        var before = jdbc.queryForList("SELECT * FROM courses ORDER BY id");
        try (var web = startWeb(PublicationProbeConfig.class)) {
            String base = "http://localhost:" + ((WebServerApplicationContext) web).getWebServer().getPort() + "/admin/courses/";
            var client = HttpClient.newHttpClient();
            for (String action : List.of("confirmPublication", "publication")) {
                var request = publicationRequest("OTHER", true);
                request.put("action", action);
                for (int id : List.of(1, 2)) {
                    assertTrue(post(client, base + id, request).body().contains("公開状態の変更先が正しくありません。"));
                }
                request.put("targetPublicationStatus", "PRIVATE");
                var unknown = post(client, base + "2", request).body();
                assertTrue(unknown.contains("公開状態を確認し、もう一度操作してください。"));
                assertFalse(unknown.contains("この講座は既に") || unknown.contains("id=\"publication-dialog\""));
                assertEquals(404, post(client, base + "999", request).statusCode());
            }
            assertEquals(0, web.getBean(java.util.concurrent.atomic.AtomicInteger.class).get());
            assertEquals(before, jdbc.queryForList("SELECT * FROM courses ORDER BY id"));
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

    @Test void courseOrderSurvivesEditsAndVisibilityChanges() throws Exception {
        // ID 1 and 2 already have fixed timestamps in setUp. The larger IDs are not the newest.
        jdbc.update("UPDATE courses SET publication_status='PUBLIC', updated_at=created_at WHERE id=1");
        jdbc.update("UPDATE courses SET summary='概要2', tools_and_materials='革', cutting_instructions='裁断' WHERE id=2");
        jdbc.update("""
                INSERT INTO courses(id,title,summary,tools_and_materials,cutting_instructions,publication_status,created_at)
                VALUES (5,'同時刻5','概要5','革','裁断','PUBLIC',TIMESTAMP '2026-01-02 00:00:00'),
                       (7,'同時刻7','概要7','革','裁断','PUBLIC',TIMESTAMP '2026-01-02 00:00:00'),
                       (3,'最新3','概要3','革','裁断','PUBLIC',TIMESTAMP '2026-01-03 00:00:00')
                """);
        var created = jdbc.queryForList("SELECT id, created_at FROM courses ORDER BY id");
        assertEquals(3, jdbc.queryForObject("SELECT COUNT(*) FROM courses WHERE id IN (2,5,7) "
                + "AND created_at=TIMESTAMP '2026-01-02 00:00:00'", Integer.class));
        System.out.println("A14 fixed dates " + created);
        try (var web = startWeb()) {
            var client = HttpClient.newHttpClient();
            String base = "http://localhost:" + ((WebServerApplicationContext) web).getWebServer().getPort();
            var all = List.of(3L, 7L, 5L, 2L, 1L);
            var visible = List.of(3L, 7L, 5L, 1L);
            assertOrder("initial", client, base, all, visible);

            var edit = saved(1);
            edit.setSummary("最古の講座を更新");
            assertTrue(service.updateCourse(1L, edit).fieldErrors().isEmpty());
            assertEquals("最古の講座を更新", saved(1).getSummary());
            assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM courses WHERE id=1 AND updated_at>created_at", Integer.class));
            assertEquals(created, jdbc.queryForList("SELECT id, created_at FROM courses ORDER BY id"));
            assertOrder("edited 1", client, base, all, visible);

            assertNull(service.changePublicationStatus(2L, "PUBLIC", saved(2)).errorMessage());
            assertEquals(created, jdbc.queryForList("SELECT id, created_at FROM courses ORDER BY id"));
            assertOrder("published 2", client, base, all, all);

            assertNull(service.changePublicationStatus(7L, "PRIVATE", saved(7)).errorMessage());
            assertEquals(created, jdbc.queryForList("SELECT id, created_at FROM courses ORDER BY id"));
            assertOrder("unpublished 7", client, base, all, List.of(3L, 5L, 2L, 1L));
        }
    }

    private void assertOrder(String stage, HttpClient client, String base,
                             List<Long> all, List<Long> visible) throws Exception {
        String select = "SELECT id, title, publication_status, created_at FROM courses";
        String order = " ORDER BY created_at DESC, id DESC";
        var adminSql = jdbc.query(select + order, (rs, i) -> rs.getLong("id"));
        var publicSql = jdbc.query(select + " WHERE publication_status = 'PUBLIC'" + order, (rs, i) -> rs.getLong("id"));
        var mapper = context.getBean(CourseMapper.class);
        assertEquals(all, adminSql);
        assertEquals(visible, publicSql);
        assertEquals(all, mapper.findAllCourses().stream().map(c -> c.getId()).toList());
        assertEquals(visible, mapper.findPublicCourses().stream().map(c -> c.getId()).toList());
        assertEquals(all, service.findAllCourses().stream().map(c -> c.getId()).toList());
        assertEquals(visible, service.findPublicCourses().stream().map(c -> c.getId()).toList());
        var adminHtml = courseLinks(get(client, base + "/admin/courses"), "/admin/courses/([0-9]+)/edit");
        var publicHtml = courseLinks(get(client, base + "/courses"), "/courses/([0-9]+)");
        System.out.printf("A14 %s admin SQL=%s HTML=%s public SQL=%s HTML=%s%n",
                stage, adminSql, adminHtml, publicSql, publicHtml);
        assertEquals(all, adminHtml);
        assertEquals(visible, publicHtml);
    }

    private static List<Long> courseLinks(HttpResponse<String> response, String path) {
        assertEquals(200, response.statusCode());
        return java.util.regex.Pattern.compile("href=\"" + path + "\"").matcher(response.body())
                .results().map(match -> Long.valueOf(match.group(1))).toList();
    }

    @Test void publicPagesDistinguishEmptyPublishedPrivateAndDeletedCourses() throws Exception {
        try (var web = startWeb()) {
            var client = HttpClient.newHttpClient();
            String list = "http://localhost:" + ((WebServerApplicationContext) web).getWebServer().getPort() + "/courses";
            jdbc.update("UPDATE courses SET title='非公開専用タイトル', summary='非公開専用概要' WHERE id=2");
            assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM courses WHERE publication_status='PRIVATE'", Integer.class));
            var empty = get(client, list);
            assertFalse(empty.body().contains("非公開専用"));
            assertFalse(empty.body().contains("class=\"course-card__title\""));
            assertFalse(empty.body().contains("course-card"));
            assertFalse(empty.body().contains("取得できませんでした"));
            assertTrue(courseLinks(empty, "/courses/([0-9]+)").isEmpty());
            assertEquals(200, empty.statusCode());
            assertTrue(empty.body().contains("公開中の講座はありません。"));
            assertFalse(empty.body().contains("再試行する"));
            assertNotFound(get(client, list + "/2"));
            assertNotFound(get(client, list + "/99999"));
            service.deleteCourse(2L);
            assertNotFound(get(client, list + "/2"));

            service.changePublicationStatus(1L, "PUBLIC", saved(1));
            jdbc.update("UPDATE courses SET title='公開テスト', summary='公開概要' WHERE id=1");
            jdbc.update("INSERT INTO courses(id,title,publication_status,created_at) VALUES "
                    + "(3,'新しい公開講座','PUBLIC',TIMESTAMP '2026-02-01 00:00:00'),"
                    + "(4,'非公開テスト','PRIVATE',CURRENT_TIMESTAMP)");
            var page = get(client, list);
            assertEquals(200, page.statusCode());
            assertTrue(page.body().contains("公開概要"));
            assertTrue(page.body().contains("新しい公開講座"));
            assertTrue(page.body().indexOf("新しい公開講座") < page.body().indexOf("公開テスト"));
            assertFalse(page.body().contains("非公開テスト"));
            var detail = get(client, list + "/1");
            assertEquals(200, detail.statusCode());
            for (String value : List.of("公開テスト", "公開概要", "革", "道具", "裁断")) {
                assertTrue(detail.body().contains(value));
            }
        }
    }

    private static void assertNotFound(HttpResponse<String> response) {
        assertEquals(404, response.statusCode());
        assertTrue(response.body().contains("講座が見つかりません"));
        assertTrue(response.body().contains("href=\"/courses\">公開講座一覧に戻る"));
        assertFalse(response.body().contains("下書き"));
        assertFalse(response.body().contains("非公開専用"));
        assertNoInternalDetails(response.body());
        assertFalse(response.body().contains("course-detail__description"));
    }

    @Configuration(proxyBeanMethods = false)
    static class ReadFailureConfig {
        @Bean ReadProbe readProbe() { return new ReadProbe(); }

        @Bean @Primary CourseService failingReads(CourseMapper mapper, ReadProbe probe) {
            return new CourseService(mapper) {
                @Override public List<com.example.taskapp.model.CourseSummary> findPublicCourses() {
                    if (!probe.fail) return super.findPublicCourses();
                    throw new CannotGetJdbcConnectionException("SELECT secret_test_value");
                }

                @Override public com.example.taskapp.model.CourseDetail findPublicCourseById(Long id) {
                    probe.detailCalls.incrementAndGet();
                    if (!probe.fail) return super.findPublicCourseById(id);
                    if (id == 3L) {
                        throw new org.springframework.dao.DataRetrievalFailureException("secret_test_value");
                    }
                    throw new org.springframework.dao.QueryTimeoutException("secret_test_value");
                }
            };
        }
    }

    static class ReadProbe {
        volatile boolean fail = true;
        final java.util.concurrent.atomic.AtomicInteger detailCalls = new java.util.concurrent.atomic.AtomicInteger();
    }

    private static void assertNoInternalDetails(String body) {
        for (String token : List.of("Whitelabel", "Exception", "stacktrace", "org.springframework",
                "com.example.taskapp", "jdbc:", "password", "SELECT", "secret_test_value", "復旧用講座")) {
            assertFalse(body.toLowerCase(Locale.ROOT).contains(token.toLowerCase(Locale.ROOT)), token);
        }
    }

    @Test void unavailablePublicDataOffersRetryWithoutExposingInternals() throws Exception {
        jdbc.update("UPDATE courses SET title='復旧用講座2',summary='概要2',tools_and_materials='革',"
                + "cutting_instructions='裁断',publication_status='PUBLIC' WHERE id=2");
        jdbc.update("INSERT INTO courses(id,title,summary,tools_and_materials,cutting_instructions,publication_status)"
                + " VALUES (3,'復旧用講座3','概要3','革','裁断','PUBLIC')");
        try (var web = startWeb(ReadFailureConfig.class)) {
            var client = HttpClient.newHttpClient();
            String list = "http://localhost:" + ((WebServerApplicationContext) web).getWebServer().getPort() + "/courses";
            var probe = web.getBean(ReadProbe.class);
            for (String path : List.of("", "/2", "/3", "/" + Long.MAX_VALUE)) {
                var response = get(client, list + path);
                String body = response.body();
                assertEquals(path.equals("/3") ? 500 : 503, response.statusCode(), path);
                assertNoInternalDetails(body);
                System.out.println("failure GET /courses" + path + " " + response.statusCode());
                assertTrue(body.contains(path.isEmpty() ? "公開講座一覧を取得できませんでした" : "講座情報を取得できませんでした"));
                assertTrue(body.contains("時間を置いて、もう一度お試しください。"));
                assertTrue(body.contains("href=\"/courses" + path + "\">再試行する"));
                assertTrue(body.contains(path.isEmpty() ? "href=\"/\">トップページに戻る"
                        : "href=\"/courses\">公開講座一覧に戻る"));
                for (String forbidden : List.of("公開中の講座はありません。", "講座が見つかりません",
                        "下書き", "course-detail__description", "secret_test_value", "Exception", "SELECT", "Whitelabel")) {
                    assertFalse(body.contains(forbidden), forbidden);
                }
            }
            int beforeInvalidIds = probe.detailCalls.get();
            for (String id : List.of("abc", "1.5", "-1", "0", "999999999999999999999999", "0x1", "+1")) {
                var invalid = get(client, list + "/" + id);
                assertNotFound(invalid);
                assertEquals(beforeInvalidIds, probe.detailCalls.get());
                System.out.println("invalid GET /courses/" + id + " " + invalid.statusCode() + " detailCalls=0");
            }

            // Remove the fault, then retry the same links against the real H2-backed mapper.
            probe.fail = false;
            var restored = get(client, list);
            assertEquals(200, restored.statusCode());
            assertTrue(restored.body().contains("復旧用講座2"));
            assertTrue(restored.body().contains("復旧用講座3"));
            for (String id : List.of("2", "3")) {
                var retry = get(client, list + "/" + id);
                assertEquals(200, retry.statusCode());
                assertTrue(retry.body().contains("復旧用講座" + id));
                assertTrue(retry.body().contains("概要" + id));
                assertFalse(retry.body().contains("再試行する"));
                System.out.println("retry GET /courses/" + id + " " + retry.statusCode());
            }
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
