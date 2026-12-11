package learn.testing.tests;

import com.microsoft.playwright.*;
import learn.testing.pages.LoginPage;
import learn.testing.support.BrowserFixture;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

@Tag("ui")
class LoginUiTest {

    private static String env(String key) {
        String value = System.getenv(key);
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalStateException(
                    "Missing environment variable: " + key
            );
        }
        return value;
    }

    @Test
    @Tag("ui")
    void userCanLogin() throws Exception {
        String baseUrl = env("UI_BASE_URL");
        String user = env("UI_USER");
        String password = env("UI_PASSWORD");

        Path artifacts = Paths.get(
                "target",
                "ui-artifacts",
                "userCanLogin-" + UUID.randomUUID()
        );
        Files.createDirectories(artifacts);

        List<String> logs = new ArrayList<>();

        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch(
                     new BrowserType.LaunchOptions().setHeadless(false));
             BrowserContext context = browser.newContext()) {

            context.tracing().start(
                    new Tracing.StartOptions()
                            .setScreenshots(true)
                            .setSnapshots(true)
                            .setSources(true)
            );

            Page page = context.newPage();

            // 仅记录排障需要的信息，避免归档完整请求体和 Cookie。
            page.onRequestFailed(request ->
                    logs.add(
                            "REQUEST_FAILED " + request.method()
                                    + " " + pathOnly(request.url())
                                    + " " + redact(request.failure(), user, password)
                    )
            );

            page.onResponse(response -> {
                if (response.status() >= 400) {
                    logs.add(
                            "HTTP_ERROR " + response.status()
                                    + " " + pathOnly(response.url())
                    );
                }
            });

            page.onPageError(error ->
                    logs.add("PAGE_ERROR " + redact(error, user, password))
            );

            page.onConsoleMessage(message -> {
                if ("error".equals(message.type())) {
                    // 保留事件类型，避免直接归档可能含页面数据的消息。
                    logs.add("CONSOLE_ERROR");
                }
            });

            Throwable primaryFailure = null;

            try {
                LoginPage loginPage = new LoginPage(page);

                loginPage.open(baseUrl);
                loginPage.fillCredentials(user, password);
                loginPage.enterCaptchaManually();
                loginPage.submit();

                // 业务断言保留在测试类中。
                assertThat(loginPage.accountMenu()).hasText(user);

                loginPage.expandAccountMenu();
                assertThat(loginPage.logoutLink()).isVisible();

                // 用于主动验证失败附件，默认关闭。
                if (Boolean.getBoolean("ui.verifyFailureArtifacts")) {
                    assertThat(loginPage.accountMenu())
                            .hasAttribute("data-ui-artifact-probe", "expected");
                }

            } catch (RuntimeException | Error failure) {
                primaryFailure = failure;

                collect(logs, "failure.png", () ->
                        page.screenshot(
                                new Page.ScreenshotOptions()
                                        .setPath(artifacts.resolve("failure.png"))
                                        .setFullPage(true)
                        )
                );

                throw failure;

            } finally {
                // 若已有断言失败，附件错误作为 suppressed exception 保留，
                // 避免附件采集覆盖原始失败。
                final Throwable original = primaryFailure;

                try {
                    context.tracing().stop(
                            new Tracing.StopOptions()
                                    .setPath(artifacts.resolve("trace.zip"))
                    );
                } catch (RuntimeException traceFailure) {
                    logs.add("ARTIFACT_ERROR trace.zip");
                    if (original != null) {
                        original.addSuppressed(traceFailure);
                    } else {
                        throw traceFailure;
                    }
                } finally {
                    try {
                        Files.write(
                                artifacts.resolve("browser.log"),
                                logs,
                                StandardCharsets.UTF_8
                        );
                    } catch (Exception logFailure) {
                        if (original != null) {
                            original.addSuppressed(logFailure);
                        } else {
                            System.err.println(
                                    "browser.log 保存失败：" + logFailure
                            );
                        }
                    }

                    System.out.println(
                            "UI 附件目录：" + artifacts.toAbsolutePath()
                    );
                }
            }
        }
    }

    private static void collect(
            List<String> logs, String name, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException attachmentFailure) {
            logs.add(
                    "ARTIFACT_ERROR " + name
                            + " " + attachmentFailure.getClass().getSimpleName()
            );
        }
    }
    @Test
    void userCanLogout() throws Exception {
        String baseUrl = BrowserFixture.env("UI_BASE_URL");
        String user = BrowserFixture.env("UI_USER");
        String password = BrowserFixture.env("UI_PASSWORD");

        BrowserFixture.run("userCanLogout", page -> {
            LoginPage loginPage = new LoginPage(page);

            // 本用例独立登录，自己建立会话。
            loginPage.open(baseUrl);
            loginPage.fillCredentials(user, password);
            loginPage.enterCaptchaManually();
            loginPage.submit();

            assertThat(loginPage.accountMenu()).hasText(user);

            loginPage.expandAccountMenu();
            loginPage.logoutLink().click();

            // 点击后，前端会先显示提示，再跳转到 /logout。
            // 等待退出后的登录页面真正出现，再进行下一次导航。
            assertThat(page.locator("input[name='username']"))
                    .isVisible(
                            new com.microsoft.playwright.assertions.LocatorAssertions
                                    .IsVisibleOptions()
                                    .setTimeout(15000)
                    );

            assertThat(page).hasURL(
                    java.util.regex.Pattern.compile(
                            ".*/login(?:\\?.*)?$"
                    )
            );


            // 此时退出流程已经完成，再检查受保护页面。
            page.navigate(baseUrl.replaceAll("/+$", "") + "/index");

            assertThat(page.locator("input[name='username']")).isVisible();
            assertThat(page.locator("input[name='password']")).isVisible();
            assertThat(page).hasURL(
                    java.util.regex.Pattern.compile(
                            ".*/login(?:\\?.*)?$"
                    )
            );
        });
    }

    private static String pathOnly(String url) {
        try {
            return java.net.URI.create(url).getPath();
        } catch (IllegalArgumentException e) {
            return "[unparseable URL]";
        }
    }

    private static String redact(
            String text, String user, String password) {
        if (text == null) {
            return "";
        }
        return text.replace(password, "***").replace(user, "***");
    }
}