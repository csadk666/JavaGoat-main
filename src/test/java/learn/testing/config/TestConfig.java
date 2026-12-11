package learn.testing.config;

public class TestConfig {

    public static String required(String key) {
        String value = System.getenv(key);
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException("缺少环境变量：" + key + "，请在 IDEA 运行配置中设置");
        }
        return value.trim();
    }

    /**
     * 测试账号的密码。本地演示库中密码与用户名相同（admin/admin、agent/agent、test/test），
     * 因此未设置 TEST_PASSWORD 时先按“密码 = 用户名”尝试；账号不同时请显式设置。
     */
    public static String passwordFor(String username) {
        String value = System.getenv("TEST_PASSWORD");
        if (value == null || value.trim().isEmpty()) {
            return username;
        }
        return value.trim();
    }

    public static String getBaseUrl() { return required("TEST_BASE_URL"); }

    public static String getSessionId() { return required("TEST_SESSION_ID"); }
}