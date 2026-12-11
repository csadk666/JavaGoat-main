package learn.testing.tests;

import com.microsoft.playwright.*;
import com.microsoft.playwright.options.RequestOptions;
import learn.testing.support.BrowserFixture;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

@Tag("ui")
class AuthIsolationUiTest {

    @Test
    void staticResourceMustNotCreateLoginSession() {
        String baseUrl = BrowserFixture.env("UI_BASE_URL")
                .replaceAll("/+$", "");

        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch();
             BrowserContext context = browser.newContext()) {

            // context.request() 与该 context 共享 Cookie。
            APIRequestContext request = context.request();

            // 禁止自动跟随跳转，直接检查服务器是否要求登录。
            APIResponse before = request.get(
                    baseUrl + "/index",
                    RequestOptions.create().setMaxRedirects(0)
            );

            int beforeStatus = before.status();
            System.out.println(
                    "访问静态资源前：status=" + beforeStatus
                            + ", Location="
                            + before.headers().get("location")
            );
            before.dispose();

            // 请求登录页实际使用的一个静态资源。
            APIResponse resource = request.get(
                    baseUrl
                            + "/static/lib/jquery-3.4.1/"
                            + "jquery-3.4.1.min.js",
                    RequestOptions.create().setMaxRedirects(0)
            );

            int resourceStatus = resource.status();
            System.out.println("静态资源：status=" + resourceStatus);
            resource.dispose();

            APIResponse after = request.get(
                    baseUrl + "/index",
                    RequestOptions.create().setMaxRedirects(0)
            );

            int afterStatus = after.status();
            System.out.println(
                    "访问静态资源后：status=" + afterStatus
                            + ", Location="
                            + after.headers().get("location")
            );
            after.dispose();

            assertEquals(302, beforeStatus,
                    "全新未登录会话访问首页应跳转登录");
            assertEquals(200, resourceStatus,
                    "用于对照的静态资源应正常返回");
            assertEquals(302, afterStatus,
                    "访问静态资源后仍应保持未登录状态");
        }
    }
}