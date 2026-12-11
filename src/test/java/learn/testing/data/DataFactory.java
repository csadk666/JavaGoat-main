package learn.testing.data;

import io.restassured.response.Response;
import learn.testing.assertions.TicketAssertions;
import learn.testing.client.TicketClient;
import org.assertj.core.api.SoftAssertions;
import org.springframework.jdbc.core.JdbcTemplate;
import top.whgojp.modules.ticket.entity.Ticket;


import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;


public class DataFactory {
    private static final String RUN_ID=UUID.randomUUID().toString().replace("-","");
    private final TicketClient client;
    private final TicketDatabaseHelper db;
    private final JdbcTemplate jdbc;

    public DataFactory(TicketClient client, TicketDatabaseHelper db, JdbcTemplate jdbc) {
        this.client = client;
        this.db = db;
        this.jdbc = jdbc;
    }

    public static class TicketFixture {
        public final String runId;
        public final String caseId;
        public final int ticketId;
        public final String title;
        public final String content;

        public TicketFixture(String runId, String caseId, int ticketId, String title, String content) {
            this.runId = runId;
            this.caseId = caseId;
            this.ticketId = ticketId;
            this.title = title;
            this.content = content;
        }
    }

    public static class TestResource implements AutoCloseable{
        public final TicketFixture data;
        public final Runnable cleanup;
        private boolean closed;

        public TestResource(TicketFixture data, Runnable cleanup) {
            this.data = data;
            this.cleanup = cleanup;
        }

        @Override
        public void close(){
            if(closed){
                return;
            }
            cleanup.run();
            closed=true;
        }
    }

    public TestResource createTicket(String caseName){
        if(caseName==null||caseName.trim().isEmpty()){
            throw new IllegalArgumentException("caseName必须填写");
        }
        String caseId = UUID.randomUUID().toString().replace("-","");
        String title="API-test-"+RUN_ID+"-"+caseId;
        String content=caseName+":"+caseId;

        Response response=  client.createTicket(title,content);
        int ticketId = TicketAssertions.assertCreateSuccessAndExtractId(response);
        TicketFixture fixture = new TicketFixture(RUN_ID, caseId, ticketId, title, content);
        System.out.printf(
                "测试资源：runId=%s, case=%s, ticketId=%d, title=%s%n",
                fixture.runId,
                caseName,
                fixture.ticketId,
                fixture.title);

        TestResource resource = new TestResource(fixture, () -> cleanOwnedTicket(fixture));
        try {
            assertOwnership(fixture);
            return resource;
        } catch (RuntimeException | AssertionError primaryFailure) {
            try{
                resource.close();
            }catch (AssertionError | Exception cleanupFailure){
                primaryFailure.addSuppressed(cleanupFailure);
            }
            throw primaryFailure;
        }
    }

    private void assertOwnership(TicketFixture fixture){
        assertThat(fixture.ticketId).isPositive();
        assertThat(fixture.title)
                .startsWith("API-test-" + fixture.runId + "-")
                .endsWith(fixture.caseId);
        Ticket actual=db.getTicket(fixture.ticketId);
        assertThat(actual).as("工单应存在，ID=%s", fixture.ticketId).isNotNull();
        assertThat(actual.getTitle()).as("工单标题应属于本次测试，ID=%s", fixture.ticketId).isEqualTo(fixture.title);
        assertThat(actual.getContent()).as("工单内容应属于本次测试，ID=%s", fixture.ticketId).isEqualTo(fixture.content);
    }

    private void cleanOwnedTicket(TicketFixture fixture){
        assertOwnership(fixture);
        db.cleanUp(fixture.ticketId);
        Integer ticketCount=jdbc.queryForObject("SELECT COUNT(*) FROM ticket WHERE title=?",
                Integer.class,
                fixture.title);
        Integer commentCount=jdbc.queryForObject("SELECT COUNT(*) FROM ticket_comment WHERE ticket_id=?",
                Integer.class,
                fixture.ticketId);
        assertThat(ticketCount).as("工单应已清理，runId=%s，title=%s", fixture.runId, fixture.title).isZero();
        assertThat(commentCount).as("工单评论应已删除，ID=%s", fixture.ticketId).isZero();
    }

    // 返回一个对象，包含了资源ID，以及回收该资源的 Runnable
//    public static class TestResource<T> {
//        public final T data;
//        public final Runnable cleanup;
//
//        public TestResource(T data, Runnable cleanup) {
//            this.data = data;
//            this.cleanup = cleanup;
//        }
//    }
//
//    // 创建账号（API 造业务数据）
//    public static TestResource<String> createAccount(String usernamePrefix) {
//        String username = usernamePrefix + "_" + UUID.randomUUID().toString().substring(0, 6);
//        Map<String, String> body = new HashMap<>();
//        body.put("username", username);
//        body.put("password", "123456");
//        // 假设调用后台的 /api/register 接口创建
//        given().contentType("application/json")
//                .body(body)
//                .post("/api/register");
//
//        // 返回资源对象和清理动作
//        Runnable cleanup = () -> {
//            // 调用清理逻辑（如果有删除用户接口就调接口，没有就SQL删）
//            System.out.println("🧹 清理账号: " + username);
//        };
//
//        return new TestResource<>(username, cleanup);
//    }
}