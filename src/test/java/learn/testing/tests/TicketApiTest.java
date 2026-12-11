package learn.testing.tests;

import io.restassured.response.Response;
import learn.testing.config.TestConfig;
import learn.testing.config.OrderTestProfileResolver;
import learn.testing.client.LoginClient;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.boot.web.server.LocalServerPort;
import org.springframework.core.env.Environment;
import learn.testing.data.DataFactory;
import org.hamcrest.Matchers;
import org.springframework.jdbc.core.JdbcTemplate;
import top.whgojp.modules.ticket.entity.Ticket;
import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import static org.assertj.core.api.Assertions.assertThat;

import learn.testing.assertions.TicketAssertions;
import learn.testing.client.TicketClient;
import learn.testing.data.TicketDatabaseHelper;
import lombok.var;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.context.annotation.Import;
import top.whgojp.Application;

import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;
import java.util.stream.IntStream;


@ActiveProfiles(resolver = OrderTestProfileResolver.class)
@SpringBootTest(classes = Application.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.config.additional-location=optional:file:./.local/")
@Import(TicketDatabaseHelper.class)
@TestMethodOrder(MethodOrderer.Random.class) // 随机乱序，验证独立性
@Tag("api")
class TicketApiTest {
    @Autowired
    private DataSource dataSource;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private static final String RUN_ID = UUID.randomUUID().toString().substring(0, 8);

    @Autowired
    private TicketDatabaseHelper dbHelper;

    @LocalServerPort
    private int port;

    @Autowired
    private Environment environment;

    private TicketClient client;

    @BeforeEach
    void login() {
        String username = TestConfig.required("TEST_USERNAME");
        String base = "http://localhost:" + port;
        client = new TicketClient(base, LoginClient.login(base, username,
                TestConfig.passwordFor(username)).getSessionId());
    }

    private DataFactory factory() {
        return new DataFactory(client, dbHelper, jdbcTemplate);
    }
    @Test
    @Tag("api")
    void shouldCreateTicket() throws Exception {
        // 与本次自动登录的用户一致。
        String expectedReporter = TestConfig.required("TEST_USERNAME");

        try (DataFactory.TestResource resource =
                     factory().createTicket("create-ticket")) {

            DataFactory.TicketFixture fixture = resource.data;
            Ticket actual = dbHelper.getTicket(fixture.ticketId);

            assertThat(actual.getTitle()).isEqualTo(fixture.title);
            assertThat(actual.getContent()).isEqualTo(fixture.content);
            assertThat(actual.getReporter()).isEqualTo(expectedReporter);
            assertThat(actual.getStatus()).isEqualTo("open");
        }
    }
    @Test
    @Tag("api")
    void shouldAssignTicket() throws Exception {
        DataFactory factory = factory();

        try (DataFactory.TestResource resource = factory.createTicket("assign-ticket")) {

            int ticketId = resource.data.ticketId;

            client.assignTicket(ticketId, "agent")
                    .then()
                    .statusCode(200)
                    .body("code", Matchers.equalTo(0));

            TicketAssertions.assertDatabaseUpdated(
                    dbHelper.getTicket(ticketId),
                    "agent",
                    "processing");
        }
    }

    @Test
    @Tag("api")
    void shouldKeepOneTicketAfterRepeatedAssignment() throws Exception {
        try(DataFactory.TestResource resource = factory().createTicket("repeat-assign-ticket")){
            DataFactory.TicketFixture fixture = resource.data;
            for(int i=0;i<2;i++){
                client.assignTicket(fixture.ticketId, "agent")
                        .then()
                        .statusCode(200)
                        .body("code", Matchers.equalTo(0));
            }
            TicketAssertions.assertDatabaseUpdated(
                    dbHelper.getTicket(fixture.ticketId),
                    "agent",
                    "processing");
            Integer count=jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM ticket WHERE title=?",
                    Integer.class,
                    fixture.title
            );
            assertThat(count)
                    .as("本次唯一标题应只对应一条工单")
                    .isEqualTo(1);
        }
    }

    @Test
    void parallelTicketsDoNotOverlap() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(4);

        try {
            List<Callable<Integer>> tasks = IntStream.range(0, 4)
                    .mapToObj(i -> (Callable<Integer>) () -> {
                        try (DataFactory.TestResource resource =
                                     factory().createTicket("parallel-" + i)) {
                            int id = resource.data.ticketId;

                            client.assignTicket(id, "agent")
                                    .then()
                                    .statusCode(200)
                                    .body("code", Matchers.equalTo(0));

                            assertThat(dbHelper.getTicket(id).getStatus())
                                    .isEqualTo("processing");

                            return id;
                        }
                    })
                    .collect(Collectors.toList());

            List<Future<Integer>> results = pool.invokeAll(tasks);

            Set<Integer> ids = new HashSet<>();
            for (Future<Integer> result : results) {
                ids.add(result.get(10, TimeUnit.SECONDS));
            }

            assertThat(ids).hasSize(4);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void httpAndDatabaseShouldUseSameEnvironment() throws Exception {
        // 第一步：检查测试实际连接的数据库，而不只看配置文件。
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData metadata = connection.getMetaData();

            // 仅输出主机、端口和库名，省略 URL 查询参数。
            String endpoint = metadata.getURL().split("\\?", 2)[0];
            String database = connection.getCatalog();

            System.out.println("HTTP 地址：" + "http://localhost:" + port);
            System.out.println("测试数据库地址：" + endpoint);
            System.out.println("测试数据库名称：" + database);

            assertThat(endpoint)
                    .as("测试应连接本项目的独立 MySQL 实例")
                    .isEqualTo(environment.getRequiredProperty("spring.datasource.url").split("\\?", 2)[0]);

            assertThat(database)
                    .as("测试数据库名称")
                    .isNotBlank();
        }

        // 第二步：通过真实 HTTP 接口创建唯一数据。
        String marker = UUID.randomUUID().toString();
        String title = "API-test-env-" + marker;
        String content = "environment-check-" + marker;

        int ticketId = -1;
        boolean ownershipVerified = false;
        Throwable primaryFailure = null;

        try {
            Response response = client.createTicket(title, content);
            ticketId = TicketAssertions.assertCreateSuccessAndExtractId(response);

            System.out.println("环境验证工单：id=" + ticketId + ", title=" + title);

            // 第三步：通过测试的数据库连接读取刚才 HTTP 创建的数据。
            Ticket ticket = dbHelper.getTicket(ticketId);

            assertThat(ticket.getTitle())
                    .as("数据库中的标题应与本次 HTTP 创建的标题一致")
                    .isEqualTo(title);

            assertThat(ticket.getContent())
                    .as("数据库中的内容应与本次 HTTP 创建的内容一致")
                    .isEqualTo(content);

            // 确认是自己的数据后，才允许执行删除。
            ownershipVerified = true;

            assertThat(ticket.getStatus())
                    .as("新建工单状态")
                    .isEqualTo("open");

        } catch (Exception | AssertionError failure) {
            primaryFailure = failure;
            throw failure;
        } finally {
            if (ownershipVerified) {
                try {
                    dbHelper.cleanUp(ticketId);

                    Integer remaining = jdbcTemplate.queryForObject(
                            "SELECT COUNT(*) FROM ticket WHERE id = ?",
                            Integer.class,
                            ticketId);

                    assertThat(remaining)
                            .as("验证结束后，本次工单应已清理")
                            .isZero();

                } catch (Exception | AssertionError cleanupFailure) {
                    if (primaryFailure != null) {
                        primaryFailure.addSuppressed(cleanupFailure);
                    } else {
                        throw cleanupFailure;
                    }
                }
            } else {
                System.err.println(
                        "数据归属尚未确认，请按唯一标题定位本次资源：" + title + "，返回 ID：" + ticketId);
            }
        }
    }


//    @Test
//    void testTicketFlowWithIndependentData() {
//        List<Runnable> cleanTasks = new ArrayList<>();
//        try {
//            // 使用已配置的登录会话；每个测试单独创建自己的工单。
//            String runId = RUN_ID + "-" + UUID.randomUUID();
//            var created = client.createTicket("独立数据测试-" + runId, "内容-" + runId);
//            final int ticketId = TicketAssertions.assertCreateSuccessAndExtractId(created);
//            cleanTasks.add(() -> dbHelper.cleanUp(ticketId));
//
//            client.assignTicket(ticketId, "agent").then()
//                    .statusCode(200)
//                    .body("code", org.hamcrest.Matchers.equalTo(0));
//            TicketAssertions.assertDatabaseUpdated(dbHelper.getTicket(ticketId), "agent", "processing");
//
//        } finally {
//            // 逆序执行清理；清理失败时让测试失败。
//            for (int i = cleanTasks.size() - 1; i >= 0; i--) {
//                cleanTasks.get(i).run();
//            }
//        }
//    }
}
