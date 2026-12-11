package learn.testing.pages;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Response;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

public class LoginPage {
    private final Page page;
    public LoginPage(Page page) {
        this.page = page;
    }
    public Locator captchaInput() {
        return page.locator("input[name='captcha']");
    }

    public void open(String url){
        page.navigate(url.replaceAll("/+$","")+"/login");

        assertThat(page.locator("input[name='username']")).isVisible();
        assertThat(page.locator("input[name='password']")).isVisible();
        assertThat(captchaInput()).isVisible();

        assertThat(page.locator("img#captcha")).isVisible();

        page.waitForFunction(
                "()=>{" +
                        "  const image = document.querySelector('img#captcha');" +
                        "  return image && image.complete && image.naturalWidth > 0;" +
                        "}"

        );
    }

    public void fillCredentials(String username, String password){
        page.locator("input[name='username']").fill(username);
        page.locator("input[name='password']").fill(password);
    }

    public void enterCaptchaManually() {
        refreshCaptcha();

        captchaInput().click();

        System.out.println(
                "请在网页中填写验证码，然后在 Playwright Inspector 点击 Resume。"
        );

        page.pause();

        String value = captchaInput().inputValue();
        if (value.trim().isEmpty()) {
            throw new IllegalStateException(
                    "验证码尚未填写，请填写后再点击 Resume。"
            );
        }
    }

    public void refreshCaptcha() {
        Locator image = page.locator("img#captcha");

        assertThat(image).isVisible();

        // 先注册响应等待，再点击图片，避免错过验证码响应。
        Response response = page.waitForResponse(
                r -> java.net.URI.create(r.url()).getPath().equals("/captcha")
                        && "GET".equals(r.request().method()),
                () -> image.click()
        );

        if (response.status() != 200) {
            throw new IllegalStateException(
                    "刷新验证码失败，HTTP 状态码：" + response.status()
            );
        }

        // 等待响应下载完毕，再检查新图片成功加载。
        String failure = response.finished();
        if (failure != null) {
            throw new IllegalStateException(
                    "验证码图片下载失败：" + failure
            );
        }

        page.waitForFunction(
                "() => {" +
                        "  const image = document.querySelector('img#captcha');" +
                        "  return image && image.complete && image.naturalWidth > 0;" +
                        "}"
        );

        // 清除旧验证码，避免提交旧值。
        captchaInput().fill("");
    }

    public void submit(){
        page.locator("button[type='submit']").click();
    }
    public Locator accountMenu() {
        return page.locator(".layuimini-setting > a");
    }
    public Locator logoutLink() {
        return page.locator("a[href='/logout']");
    }
    public void expandAccountMenu() {
        accountMenu().hover();
    }

}
