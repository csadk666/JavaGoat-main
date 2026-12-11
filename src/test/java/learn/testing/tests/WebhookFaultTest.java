package learn.testing.tests;

import learn.testing.config.TestConfig;
import learn.testing.config.OrderTestProfileResolver;
import learn.testing.client.LoginClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.server.LocalServerPort;
import top.whgojp.Application;

import com.github.tomakehurst.wiremock.WireMockServer;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;

@ActiveProfiles(resolver = OrderTestProfileResolver.class)
@SpringBootTest(classes = Application.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.config.additional-location=optional:file:./.local/")
@Tag("api")
public class WebhookFaultTest {
    private WireMockServer webhookMock;
    @LocalServerPort
    private int port;
    private String base;
    private String sessionId;
    
    @BeforeEach
    void startMock(){
        base = "http://localhost:" + port;
        String username = TestConfig.required("TEST_USERNAME");
        sessionId = LoginClient.login(base, username, TestConfig.passwordFor(username)).getSessionId();
        webhookMock  = new WireMockServer(options().dynamicPort());
        webhookMock.start();
        System.out.println("Webhook Mock 地址：" + webhookMock.baseUrl());
    }

    @AfterEach
    void stopMock(){
        if(webhookMock!=null){
            webhookMock.stop();
        }
    }
    @Test
    void mockShouldReturnNormalResponse() {
        webhookMock.stubFor(get(urlEqualTo("/hook"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withBody("webhook-ok")));

        String targetUrl=webhookMock.baseUrl()+"/hook";
        System.out.println(
                "Mock 边界：真实 JavaGoat Webhook 接口及 HTTP 调用；"
                        + "外部 Webhook 接收方由 WireMock 替代");
        System.out.println("模拟目标地址：" + targetUrl);

        given()
                .baseUri(base)
                .cookie("JSESSIONID", sessionId)
                .redirects().follow(false)
                .header("X-Role", "admin")
                .contentType("application/x-www-form-urlencoded")
                .formParams("url",targetUrl)
        .when()
                .post("/admin/integrations/webhook/test")
        .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("code",equalTo(0))
                .body("msg",equalTo("status=200"));
        webhookMock.verify(1,getRequestedFor(urlEqualTo("/hook")));
    }

    @Test
    void applicationShouldReportWebhook500() {
        // 主动制造外部服务 HTTP 500。
        webhookMock.stubFor(get(urlEqualTo("/hook"))
                .willReturn(aResponse()
                        .withStatus(500)
                        .withBody("upstream-error")));

        String targetUrl = webhookMock.baseUrl() + "/hook";

        System.out.println(
                "Mock 边界：真实 JavaGoat 控制器和 HTTP 调用；"
                        + "外部 Webhook 由 WireMock 替代，主动返回 HTTP 500");

        given()
                .baseUri(base)
                .cookie("JSESSIONID", sessionId)
                .header("X-Role", "admin")
                .redirects().follow(false)
                .contentType("application/x-www-form-urlencoded")
                .formParam("url", targetUrl)
                .when()
                .post("/admin/integrations/webhook/test")
                .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("code", equalTo(0))
                .body("msg", equalTo("status=500"));

        webhookMock.verify(
                1,
                getRequestedFor(urlEqualTo("/hook")));
    }

    @Test
    void applicationShouldReportWebhookTimeout() {
        // 应用读取超时为 3000ms；模拟服务延迟 6000ms。
        webhookMock.stubFor(get(urlEqualTo("/hook"))
                .willReturn(aResponse()
                        .withFixedDelay(6000)
                        .withStatus(200)
                        .withBody("late-response")));

        System.out.println(
                "Mock 边界：真实 JavaGoat 控制器和 HttpURLConnection；"
                        + "外部 Webhook 由 WireMock 替代，延迟 6000ms 制造读取超时");

        given()
                .baseUri(base)
                .cookie("JSESSIONID", sessionId)
                .header("X-Role", "admin")
                .redirects().follow(false)
                .contentType("application/x-www-form-urlencoded")
                .formParam("url", webhookMock.baseUrl() + "/hook")
                .when()
                .post("/admin/integrations/webhook/test")
                .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("code", equalTo(500))
                .body("msg", Matchers.containsString("timed out"));

        webhookMock.verify(
                1,
                getRequestedFor(urlEqualTo("/hook")));
    }
}
