package learn.testing.tests;

import org.junit.jupiter.api.Disabled;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import top.whgojp.Application;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import io.restassured.response.Response;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import top.whgojp.modules.ticket.entity.Ticket;
import top.whgojp.modules.ticket.mapper.TicketMapper;

import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;

@Disabled("保留旧版学习代码，由 TicketApiTest 替代")
@ActiveProfiles("local")
@SpringBootTest(
        classes = Application.class,
        webEnvironment = SpringBootTest.WebEnvironment.MOCK,
        properties = "spring.config.additional-location=file:./.local/"
)
@Tag("legacy")
class OldTicketApiTest {

    @Autowired
    private TicketMapper ticketMapper;
    private static String required(String key) {
        String value = System.getenv(key);
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalStateException("Missing " + key);
        }
        return value.trim();
    }

    @Test
    @Tag("legacy")
    void createsCommentsAndAssignsTicket() {
        String base = System.getenv("TEST_BASE_URL");
        if (base == null || base.trim().isEmpty()) {
            base = "http://127.0.0.1:18080";
        }

        String sessionId = required("TEST_SESSION_ID");
        String assignee = "agent";

        String runId = UUID.randomUUID().toString();
        String title = "API-test-" + runId;
        String content = "Ticket content " + runId;
        String comment = "Follow-up " + runId;

        // 1. 确认会话有效，避免把登录页误认为业务成功响应。
        given()
                .baseUri(base)
                .cookie("JSESSIONID", sessionId)
                .redirects().follow(false)
                .when()
                .get("/tickets/new")
                .then()
                .statusCode(200)
                .contentType("text/html")
                .body(org.hamcrest.Matchers.containsString("/tickets/create"));

        // 2. 创建工单：实际接口使用表单，成功后返回重定向。
        Response created = given()
                .baseUri(base)
                .cookie("JSESSIONID", sessionId)
                .redirects().follow(false)
                .contentType("application/x-www-form-urlencoded")
                .formParam("title", title)
                .formParam("content", content)
                .formParam("category", "general")
                .formParam("priority", "medium")
                .when()
                .post("/tickets/create")
                .then()
                .statusCode(302)
                .extract().response();

        // 3. 从 Location 中提取工单 ID，支持绝对地址和相对路径。
        String location = created.getHeader("Location");
        assertThat(location).as("创建后应返回 Location").isNotBlank();

        Matcher matcher = Pattern
                .compile("/tickets/(\\d+)(?:[?#].*)?$")
                .matcher(location);

        assertThat(matcher.find())
                .as("Location 应指向新建工单，实际为 %s", location)
                .isTrue();

        int ticketId = Integer.parseInt(matcher.group(1));

        // 输出数据标识，便于排查和后续清理。
        System.out.println("本次工单 ID: " + ticketId);
        System.out.println("本次工单标题: " + title);

        // 4. 查询详情：该接口返回 HTML。
        String initialHtml = given()
                .baseUri(base)
                .cookie("JSESSIONID", sessionId)
                .redirects().follow(false)
                .when()
                .get("/tickets/{id}", ticketId)
                .then()
                .statusCode(200)
                .contentType("text/html")
                .extract().asString();

        assertThat(initialHtml)
                .contains(title)
                .contains(content)
                .containsPattern("状态：\\s*<span[^>]*>open</span>");

        // 5. 添加评论。
        Response commented = given()
                .baseUri(base)
                .cookie("JSESSIONID", sessionId)
                .redirects().follow(false)
                .contentType("application/x-www-form-urlencoded")
                .formParam("content", comment)
                .when()
                .post("/tickets/{id}/comments", ticketId)
                .then()
                .statusCode(302)
                .extract().response();

        assertThat(commented.getHeader("Location"))
                .matches(".*\\/tickets\\/" + ticketId + "(?:[?#].*)?$");

        // 6. 转派：实际接口返回 JSON，成功业务码为数字 0。
        given()
                .baseUri(base)
                .cookie("JSESSIONID", sessionId)
                .redirects().follow(false)
                .contentType("application/x-www-form-urlencoded")
                .formParam("assignee", assignee)
                .when()
                .get("/tickets/{id}/assign", ticketId)
                .then()
                .statusCode(200)
                .body("code", equalTo(0))
                .body("msg", equalTo("已转派给 " + assignee));

        // 7. 再次查询，确认评论、处理人、状态已经保存。
        String finalHtml = given()
                .baseUri(base)
                .cookie("JSESSIONID", sessionId)
                .redirects().follow(false)
                .when()
                .get("/tickets/{id}", ticketId)
                .then()
                .statusCode(200)
                .contentType("text/html")
                .extract().asString();

        assertThat(finalHtml)
                .contains(title)
                .contains(comment)
                .containsPattern("状态：\\s*<span[^>]*>processing</span>")
                .containsPattern("处理人：\\s*<span[^>]*>"
                        + Pattern.quote(assignee) + "</span>");

        // 使用 MyBatis-Plus 的 LambdaQueryWrapper 查询数据库
        LambdaQueryWrapper<Ticket> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(Ticket::getId, ticketId);

        Ticket dbTicket = ticketMapper.selectOne(queryWrapper);

        // 断言数据库证据
        assertThat(dbTicket).as("数据库中应存在该工单").isNotNull();
        assertThat(dbTicket.getAssignee()).as("数据库处理人应更新").isEqualTo("agent");
        assertThat(dbTicket.getStatus()).as("数据库状态应更新").isEqualTo("processing");

//         如果你有 CommentMapper，顺便断言评论也落库了
//         LambdaQueryWrapper<TicketComment> commentQuery = new LambdaQueryWrapper<>();
//         commentQuery.eq(TicketComment::getTicketId, ticketId);
//         List<TicketComment> comments = ticketCommentMapper.selectList(commentQuery);
//         assertThat(comments).hasSize(1).extracting(TicketComment::getContent).contains(comment);

        System.out.println("✅ 数据库断言通过！工单状态和转派人已成功落库。");
    }

}
