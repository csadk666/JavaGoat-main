package learn.testing.tests;

import com.microsoft.playwright.Locator;
import learn.testing.pages.LoginPage;
import learn.testing.support.BrowserFixture;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.regex.Pattern;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("ui")
class LoginSessionUiTest {

    @Test
    void incorrectPasswordShowsError() throws Exception {
        String baseUrl = BrowserFixture.env("UI_BASE_URL");
        String user = BrowserFixture.env("UI_USER");
        String correctPassword = BrowserFixture.env("UI_PASSWORD");

        // 与已知正确密码保持不同。
        String incorrectPassword = correctPassword + "-incorrect";

        BrowserFixture.run("incorrectPasswordShowsError", page -> {
            LoginPage loginPage = new LoginPage(page);

            loginPage.open(baseUrl);
            loginPage.fillCredentials(user, incorrectPassword);

            // 必须填写正确验证码，才能进入密码校验。
            loginPage.enterCaptchaManually();
            loginPage.submit();

            assertThat(page).hasURL(
                    Pattern.compile(".*/login\\?error=1$")
            );

            Locator error = page.locator(
                    ".admin-login-background-right .col-sm-12 > p"
            );

            assertThat(error).isVisible();
            assertThat(error).hasText(
                    Pattern.compile(
                            "用户名或密码错误！"
                                    + "|Username or password is incorrect\\."
                    )
            );

            assertThat(page.locator("input[name='password']"))
                    .isVisible();
        });
    }

    @Test
    @Tag("ui-auto")
    void captchaCanBeRefreshed() throws Exception {
        String baseUrl = BrowserFixture.env("UI_BASE_URL");

        BrowserFixture.run("captchaCanBeRefreshed", page -> {
            LoginPage loginPage = new LoginPage(page);
            loginPage.open(baseUrl);

            Locator image = page.locator("img#captcha");
            String previousSrc = image.getAttribute("src");

            // 模拟用户已输入旧验证码。
            loginPage.captchaInput().fill("OLD1");

            // 复用你现有的方法：
            // 等待响应、检查下载完成、等待图片加载、清空旧输入。
            loginPage.refreshCaptcha();

            String currentSrc = image.getAttribute("src");

            assertNotEquals(
                    previousSrc,
                    currentSrc,
                    "点击刷新后，验证码图片地址应更新"
            );

            assertThat(image).isVisible();

            assertTrue(
                    Boolean.TRUE.equals(
                            image.evaluate(
                                    "image => image.complete"
                                            + " && image.naturalWidth > 0"
                            )
                    ),
                    "刷新后的验证码图片应加载成功"
            );

            assertThat(loginPage.captchaInput()).hasValue("");
        });
    }

    @Test
    void loginSurvivesPageReload() throws Exception {
        String baseUrl = BrowserFixture.env("UI_BASE_URL");
        String user = BrowserFixture.env("UI_USER");
        String password = BrowserFixture.env("UI_PASSWORD");

        BrowserFixture.run("loginSurvivesPageReload", page -> {
            LoginPage loginPage = new LoginPage(page);

            loginPage.open(baseUrl);
            loginPage.fillCredentials(user, password);
            loginPage.enterCaptchaManually();
            loginPage.submit();

            // 先确认登录完成，再刷新。
            assertThat(loginPage.accountMenu()).hasText(user);

            page.reload();

            // 同一个 context 保留会话，刷新后仍应显示账号。
            assertThat(loginPage.accountMenu()).hasText(user);

            loginPage.expandAccountMenu();
            assertThat(loginPage.logoutLink()).isVisible();
        });
    }

    @Test
    @Tag("ui-auto")
    void anonymousUserIsRedirectedToLogin() throws Exception {
        String baseUrl = BrowserFixture.env("UI_BASE_URL");

        BrowserFixture.run(
                "anonymousUserIsRedirectedToLogin",
                page -> {
                    // Fixture 为本用例创建全新 context，
                    // 其中没有其他用例的登录 Cookie。
                    page.navigate(
                            baseUrl.replaceAll("/+$", "") + "/index"
                    );

                    assertThat(page).hasURL(
                            Pattern.compile(".*/login(?:\\?.*)?$")
                    );

                    assertThat(
                            page.locator("input[name='username']")
                    ).isVisible();

                    assertThat(
                            page.locator("input[name='password']")
                    ).isVisible();

                    assertThat(
                            page.locator("input[name='captcha']")
                    ).isVisible();
                }
        );
    }
}