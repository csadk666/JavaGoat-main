package learn.testing.client;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.restassured.filter.session.SessionFilter;
import io.restassured.response.Response;
import org.slf4j.LoggerFactory;
import top.whgojp.modules.system.controller.LoginController;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static io.restassured.RestAssured.given;

/**
 * 在测试进程内完成一次真实表单登录，拿到可用的 SessionFilter。
 *
 * 为什么不复用浏览器里的 TEST_SESSION_ID：
 * 测试用 RANDOM_PORT 在测试 JVM 内启动独立应用实例，Tomcat 的 HttpSession 属于该实例，
 * 别的进程的 JSESSIONID 送过来只会被当成未登录，Spring Security 直接 302 到 /login。
 *
 * 验证码只写入服务端 HttpSession，外部进程读不到，所以从同一 JVM 里
 * LoginController 打出的日志中取出本次验证码。测试并未绕过校验逻辑。
 */
public final class LoginClient {

    /** 日志：session id xxx， 生成的验证码 4zOe */
    private static final Pattern CAPTCHA_CODE =
            Pattern.compile("(?:验证码|captcha)\\s*[:：]?\\s*([A-Za-z0-9]{4})\\s*$");

    private LoginClient() {
    }

    public static SessionFilter login(String baseUri, String username, String password) {
        SessionFilter session = new SessionFilter();

        String captcha = fetchCaptcha(baseUri, session, username);

        Response response = given()
                .baseUri(baseUri)
                .filter(session)
                .redirects().follow(false)
                .contentType("application/x-www-form-urlencoded")
                .formParam("username", username)
                .formParam("password", password)
                .formParam("captcha", captcha)
                .when()
                .post("/loginProcess");

        String location = response.getHeader("Location");
        boolean success = response.statusCode() == 302
                && location != null
                && location.contains("/index");

        if (!success) {
            throw new IllegalStateException(String.format(
                    "测试账号登录失败：username=%s, status=%d, Location=%s。"
                            + "请确认 TEST_USERNAME / TEST_PASSWORD 与数据库中的账号一致。",
                    username, response.statusCode(), location));
        }

        return session;
    }

    private static String fetchCaptcha(String baseUri, SessionFilter session, String username) {
        Logger loginLogger = (Logger) LoggerFactory.getLogger(LoginController.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        loginLogger.addAppender(appender);

        try {
            given()
                    .baseUri(baseUri)
                    .filter(session)
                    .redirects().follow(false)
                    .when()
                    .get("/captcha")
                    .then()
                    .statusCode(200);

            String code = latestCaptcha(appender.list);
            if (code == null) {
                throw new IllegalStateException(
                        "取验证码失败：/captcha 已返回，但日志中没有可解析的验证码。username=" + username);
            }
            return code;

        } finally {
            loginLogger.detachAppender(appender);
            appender.stop();
        }
    }

    private static String latestCaptcha(List<ILoggingEvent> events) {
        for (int i = events.size() - 1; i >= 0; i--) {
            String message = events.get(i).getFormattedMessage();
            if (message == null) {
                continue;
            }
            Matcher matcher = CAPTCHA_CODE.matcher(message);
            if (matcher.find()) {
                return matcher.group(1);
            }
        }
        return null;
    }
}
