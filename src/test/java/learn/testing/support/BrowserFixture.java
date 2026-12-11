package learn.testing.support;

import com.microsoft.playwright.*;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class BrowserFixture {

    private BrowserFixture() {
    }

    @FunctionalInterface
    public interface UiScenario {
        void run(Page page) throws Exception;
    }

    @FunctionalInterface
    private interface ArtifactAction {
        void run() throws Exception;
    }

    public static String env(String key) {
        String value = System.getenv(key);
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalStateException(
                    "Missing environment variable: " + key
            );
        }
        return value;
    }

    public static void run(String testName, UiScenario scenario)
            throws Exception {

        String browserName = System.getProperty(
                "ui.browser", "chromium"
        ).trim().toLowerCase(java.util.Locale.ROOT);

        boolean headless = Boolean.parseBoolean(
                System.getProperty("ui.headless", "false")
        );

        int viewportWidth = Integer.parseInt(
                System.getProperty("ui.viewport.width", "1280")
        );

        int viewportHeight = Integer.parseInt(
                System.getProperty("ui.viewport.height", "800")
        );

        if (viewportWidth <= 0 || viewportHeight <= 0) {
            throw new IllegalArgumentException("视口宽高必须大于 0");
        }

        Path artifacts = Paths.get(
                "target",
                "ui-artifacts",
                testName + "-" + browserName
                        + "-" + viewportWidth + "x" + viewportHeight
                        + "-" + UUID.randomUUID()
        );
        Files.createDirectories(artifacts);

        List<String> logs = new ArrayList<>();
        String threadName = Thread.currentThread().getName();

        logs.add("THREAD " + threadName);

        System.out.println(
                "UI START test=" + testName
                        + " thread=" + threadName
                        + " time=" + java.time.Instant.now()
        );

        logs.add("BROWSER " + browserName);
        logs.add("HEADLESS " + headless);
        logs.add("VIEWPORT " + viewportWidth + "x" + viewportHeight);

        try (Playwright playwright = Playwright.create();
             Browser browser = selectBrowser(playwright, browserName).launch(
                     new BrowserType.LaunchOptions()
                             .setHeadless(headless));
             BrowserContext context = browser.newContext(
                     new Browser.NewContextOptions()
                             .setViewportSize(
                                     viewportWidth,
                                     viewportHeight
                             ))) {
            context.tracing().start(
                    new Tracing.StartOptions()
                            .setScreenshots(true)
                            .setSnapshots(true)
                            .setSources(true)
            );

            Page page = context.newPage();

            page.onRequestFailed(request ->
                    logs.add(
                            "REQUEST_FAILED "
                                    + request.method() + " "
                                    + pathOnly(request.url()) + " "
                                    + redact(request.failure())
                    )
            );

            page.onResponse(response -> {
                if (response.status() >= 400) {
                    logs.add(
                            "HTTP_ERROR "
                                    + response.status() + " "
                                    + pathOnly(response.url())
                    );
                }
            });

            page.onPageError(error ->
                    logs.add("PAGE_ERROR " + redact(error))
            );

            page.onConsoleMessage(message -> {
                if ("error".equals(message.type())) {
                    logs.add("CONSOLE_ERROR");
                }
            });

            Throwable primaryFailure = null;

            try {
                scenario.run(page);

            } catch (Exception | Error failure) {
                primaryFailure = failure;

                saveArtifact(
                        logs,
                        failure,
                        "failure.png",
                        () -> page.screenshot(
                                new Page.ScreenshotOptions()
                                        .setPath(
                                                artifacts.resolve("failure.png")
                                        )
                                        .setFullPage(true)
                        )
                );

                throw failure;

            } finally {
                // 清理时分别尝试保存 Trace 和日志。
                // 已有测试异常时，附件异常附加到原异常上。
                List<Exception> cleanupErrors = new ArrayList<>();

                try {
                    context.tracing().stop(
                            new Tracing.StopOptions()
                                    .setPath(artifacts.resolve("trace.zip"))
                    );
                } catch (Exception error) {
                    logs.add("ARTIFACT_ERROR trace.zip");
                    cleanupErrors.add(error);
                }

                try {
                    Files.write(
                            artifacts.resolve("browser.log"),
                            logs,
                            StandardCharsets.UTF_8
                    );
                } catch (Exception error) {
                    cleanupErrors.add(error);
                }

                System.out.println(
                        "UI 附件目录：" + artifacts.toAbsolutePath()
                );

                if (primaryFailure != null) {
                    for (Exception error : cleanupErrors) {
                        primaryFailure.addSuppressed(error);
                    }
                } else if (!cleanupErrors.isEmpty()) {
                    IllegalStateException failure =
                            new IllegalStateException("UI 附件保存失败");

                    for (Exception error : cleanupErrors) {
                        failure.addSuppressed(error);
                    }

                    throw failure;
                }
                System.out.println(
                        "UI END test=" + testName
                                + " thread=" + threadName
                                + " time=" + java.time.Instant.now()
                );
            }
        }
    }

    private static void saveArtifact(
            List<String> logs,
            Throwable original,
            String name,
            ArtifactAction action) {

        try {
            action.run();
        } catch (Exception error) {
            logs.add(
                    "ARTIFACT_ERROR " + name + " "
                            + error.getClass().getSimpleName()
            );
            original.addSuppressed(error);
        }
    }

    private static String pathOnly(String url) {
        try {
            return URI.create(url).getPath();
        } catch (IllegalArgumentException error) {
            return "[unparseable URL]";
        }
    }

    private static String redact(String text) {
        if (text == null) {
            return "";
        }

        String result = text;
        for (String key : new String[]{"UI_PASSWORD", "UI_USER"}) {
            String value = System.getenv(key);
            if (value != null && !value.isEmpty()) {
                result = result.replace(value, "***");
            }
        }
        return result;
    }
    private static BrowserType selectBrowser(
            Playwright playwright, String browserName) {

        switch (browserName) {
            case "chromium":
                return playwright.chromium();
            case "firefox":
                return playwright.firefox();
            case "webkit":
                return playwright.webkit();
            default:
                throw new IllegalArgumentException(
                        "不支持的 ui.browser：" + browserName
                                + "，请选择 chromium、firefox 或 webkit"
                );
        }
    }


}