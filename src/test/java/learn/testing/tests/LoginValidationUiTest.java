package learn.testing.tests;


import com.microsoft.playwright.Locator;
import learn.testing.pages.LoginPage;
import learn.testing.support.BrowserFixture;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.regex.Pattern;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("ui")
@Tag("ui-auto")
@Tag("ui-smoke")
public class LoginValidationUiTest {
    // 测试密码有值,只留下用户名为空
    @Test
    void usernameIsRequired() throws Exception {
        String baseUrl = BrowserFixture.env("UI_BASE_URL");
        BrowserFixture.run("usernameIsRequired", page -> {
            LoginPage loginPage = new LoginPage(page);
            loginPage.open(baseUrl);

            // 密码有值
            loginPage.fillCredentials("", "validation-only");
            loginPage.submit();

            Locator username = page.locator("input[name='username']");

            // 验证HTML required 校验确实触发
            assertTrue(
                    Boolean.TRUE.equals(
                            username.evaluate(
                                    "input => input.validity.valueMissing"
                            )
                    ),
                    "用户名为空时，应触发必填校验"
            );
            // 点击提交后，浏览器应将焦点放到首个无效字段。
            assertThat(username).isFocused();
            assertThat(page).hasURL(
                    Pattern.compile(".*/login(?:\\?.*)?$")
            );
        });
    }

    @Test
    void passwordIsRequired() throws Exception {
        String baseUrl = BrowserFixture.env("UI_BASE_URL");
        BrowserFixture.run("passwordIsRequired", page -> {
            LoginPage loginPage = new LoginPage(page);
            loginPage.open(baseUrl);

            loginPage.fillCredentials("validation-only", "");
            loginPage.submit();

            Locator password = page.locator("input[name='password']");
            assertTrue(
                    Boolean.TRUE.equals(
                            password.evaluate(
                                    "input => input.validity.valueMissing"
                            )
                    ),
                    "密码为空时，应触发必填校验"
            );
            assertThat(password).isFocused();
            assertThat(page).hasURL(
                    Pattern.compile(".*/login(?:\\?.*)?$")
            );
        });
    }

    @Test
    void emptyCaptchaShowsError() throws Exception {
        String baseUrl = BrowserFixture.env("UI_BASE_URL");
        String user = BrowserFixture.env("UI_USER");
        String password = BrowserFixture.env("UI_PASSWORD");

        BrowserFixture.run("emptyCaptchaShowsError", page -> {
            LoginPage loginPage = new LoginPage(page);
            loginPage.open(baseUrl);

            loginPage.fillCredentials(user, password);
            loginPage.captchaInput().fill("");
            loginPage.submit();

            // URL 断言会等待提交后的跳转完成。
            assertThat(page).hasURL(
                    Pattern.compile(".*/login\\?error=5$")
            );

            // 同时验证用户能看到错误提示。
            Locator error = page.locator(
                    ".admin-login-background-right .col-sm-12 > p"
            );

            assertThat(error).isVisible();
            assertThat(error).hasText(
                    Pattern.compile(
                            "验证码不能为空！|Captcha cannot be empty\\."
                    )
            );

            assertThat(page.locator("input[name='username']"))
                    .isVisible();
        });
    }

    @Test
    void incorrectCaptchaShowsError() throws Exception {
        String baseUrl = BrowserFixture.env("UI_BASE_URL");
        String user = BrowserFixture.env("UI_USER");
        String password = BrowserFixture.env("UI_PASSWORD");

        BrowserFixture.run("incorrectCaptchaShowsError", page -> {
            LoginPage loginPage = new LoginPage(page);
            loginPage.open(baseUrl);

            loginPage.fillCredentials(user, password);

            // 当前后端生成的是 4 位验证码。
            // 使用 5 位字符串，避免随机碰巧填对。
            loginPage.captchaInput().fill("ABCDE");
            loginPage.submit();

            assertThat(page).hasURL(
                    Pattern.compile(".*/login\\?error=7$")
            );

            Locator error = page.locator(
                    ".admin-login-background-right .col-sm-12 > p"
            );

            assertThat(error).isVisible();
            assertThat(error).hasText(
                    Pattern.compile(
                            "验证码错误！|Captcha is incorrect\\."
                    )
            );

            assertThat(page.locator("input[name='username']"))
                    .isVisible();
        });
    }
}
