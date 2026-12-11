package learn.testing.assertions;

import io.restassured.response.Response;
import top.whgojp.modules.ticket.entity.Ticket;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import static org.assertj.core.api.Assertions.assertThat;

public class TicketAssertions {

    // 1. 校验创建接口是否成功并提取 ID
    public static int assertCreateSuccessAndExtractId(Response response) {
        assertThat(response.statusCode()).as("创建工单应返回 302").isEqualTo(302);

        String location = response.getHeader("Location");
        assertThat(location).as("创建响应应包含 Location 头").isNotNull();

        // 使用正则表达式健壮地提取 ID
        Matcher matcher = Pattern.compile("/tickets/(\\d+)(?:[?#].*)?$").matcher(location);
        assertThat(matcher.find())
                .as("Location 应指向新建工单，实际为: %s", location)
                .isTrue();

        return Integer.parseInt(matcher.group(1));
    }

    // 2. 校验数据库落库情况
    public static void assertDatabaseUpdated(Ticket ticket, String expectedAssignee, String expectedStatus) {
        assertThat(ticket).as("数据库中应存在该工单").isNotNull();
        assertThat(ticket.getAssignee()).as("数据库处理人应更新").isEqualTo(expectedAssignee);
        assertThat(ticket.getStatus()).as("数据库状态应更新").isEqualTo(expectedStatus);
    }

    // 3. 顺便帮你补一个：校验页面 HTML 是否包含特定内容
    public static void assertHtmlContains(String html, String expectedText) {
        assertThat(html).contains(expectedText);
    }
}