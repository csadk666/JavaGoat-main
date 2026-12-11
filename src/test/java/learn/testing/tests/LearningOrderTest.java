package learn.testing.tests;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.restassured.response.Response;
import learn.testing.client.LearningOrderClient;
import learn.testing.client.LoginClient;
import learn.testing.config.TestConfig;
import learn.testing.config.OrderTestProfileResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import top.whgojp.Application;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.*;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;

@ActiveProfiles(resolver = OrderTestProfileResolver.class)
@SpringBootTest(
        classes = Application.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.config.additional-location=optional:file:./.local/",
        }
)
@Tag("integration")
class LearningOrderTest {


    private static final String RUN_ID =
            UUID.randomUUID().toString().replace("-", "");

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private ObjectMapper objectMapper;

    @LocalServerPort
    private int port;

    private LearningOrderClient client;

    @BeforeEach
    void setUp() {
        // 本测试在测试 JVM 内用 RANDOM_PORT 启动应用，浏览器里的 TEST_SESSION_ID 在这里无效，
        // 因此先在同一个 JVM 的真实登录接口上登录，拿到本次测试专用会话。
        String username = TestConfig.required("TEST_USERNAME");

        client = new LearningOrderClient(
                port,
                LoginClient.login(
                        "http://localhost:" + port,
                        username,
                        TestConfig.passwordFor(username)));
    }

    @Test
    void sameKeySameParametersReturnsOriginalOrder() throws Exception {
        String username = TestConfig.required("TEST_USERNAME");
        Long userId = jdbc.queryForObject(
                "SELECT id FROM `user` WHERE username = ?", Long.class, username);
        assertThat(userId).as("测试登录用户应存在").isNotNull();

        Map<String, Object> evidence = new LinkedHashMap<>();
        evidence.put("caseName", "same-key-same-parameters");
        evidence.put("runId", RUN_ID);
        evidence.put("userId", userId);

        try (ProductResource product = createProduct(10)) {
            String key = "same-" + UUID.randomUUID().toString().replace("-", "");
            evidence.put("productId", product.id);
            evidence.put("idempotencyKey", key);
            evidence.put("requestedQuantity", 3);
            evidence.put("initialStock", 10);

            Response first  = client.placeOrder(product.id, 3, key);
            Response second = client.placeOrder(product.id, 3, key);

            // —— 先查库、先存证据 ——
            Integer actualStock = jdbc.queryForObject(
                    "SELECT stock FROM learning_product WHERE id = ?", Integer.class, product.id);

            List<Map<String,Object>> orders = jdbc.queryForList(
                    "SELECT id, run_id, user_id, product_id, quantity, status " +
                            "FROM learning_order WHERE user_id = ? AND idempotency_key = ?",
                    userId, key);

            Integer productOrderCount = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM learning_order WHERE product_id = ? AND run_id = ?",
                    Integer.class, product.id, RUN_ID);

            Integer successQuantity = jdbc.queryForObject(
                    "SELECT COALESCE(SUM(quantity),0) FROM learning_order " +
                            "WHERE product_id = ? AND run_id = ? AND status = 'SUCCESS'",
                    Integer.class, product.id, RUN_ID);

            evidence.put("firstHttpStatus",  first.statusCode());
            evidence.put("secondHttpStatus", second.statusCode());
            evidence.put("firstBody",  first.asString());
            evidence.put("secondBody", second.asString());
            evidence.put("firstOrderId",  safeOrderId(first));
            evidence.put("secondOrderId", safeOrderId(second));
            evidence.put("finalStock", actualStock);
            evidence.put("databaseOrderCount", productOrderCount);
            evidence.put("databaseQuantity", successQuantity);
            evidence.put("databaseStatus", orders.isEmpty() ? null : orders.get(0).get("status"));
            evidence.put("orders", orders);

            // —— 再断言 ——
            first.then().statusCode(200).body("code", equalTo(0));
            second.then().statusCode(200).body("code", equalTo(0));

            Long firstOrderId  = first.jsonPath().getLong("data.orderId");
            Long secondOrderId = second.jsonPath().getLong("data.orderId");
            assertThat(firstOrderId).isNotNull().isPositive();
            assertThat(secondOrderId).as("同键同参应返回原订单").isEqualTo(firstOrderId);

            assertThat(actualStock).as("库存只扣一次").isEqualTo(7);
            assertThat(orders).as("同键应只对应一笔订单").hasSize(1);
            assertThat(productOrderCount).as("本商品应只有一笔订单").isEqualTo(1);
            assertThat(successQuantity).as("成功订单数量之和").isEqualTo(3);

            Map<String,Object> order = orders.get(0);
            assertThat(((Number) order.get("id")).longValue()).isEqualTo(firstOrderId);
            assertThat(order.get("run_id")).isEqualTo(RUN_ID);
            assertThat(((Number) order.get("product_id")).longValue()).isEqualTo(product.id);
            assertThat(((Number) order.get("quantity")).intValue()).isEqualTo(3);
            assertThat(order.get("status")).isEqualTo("SUCCESS");

        } finally {
            // 无论成功失败，证据都落盘
            Path dir = Paths.get("target", "test-evidence", RUN_ID);
            Files.createDirectories(dir);
            objectMapper.writerWithDefaultPrettyPrinter()
                    .writeValue(dir.resolve("same-key-same-params.json").toFile(), evidence);
            System.out.println("证据：" + dir.toAbsolutePath());
        }
    }


    // 简单商品工厂：当前没有商品创建 API，先明确使用 SQL 造数。
    private ProductResource createProduct(int stock) {
        String name = "API-test-product-" + UUID.randomUUID();

        KeyHolder keys = new GeneratedKeyHolder();

        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO learning_product (run_id, name, stock) " +
                            "VALUES (?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS);

            statement.setString(1, RUN_ID);
            statement.setString(2, name);
            statement.setInt(3, stock);
            return statement;
        }, keys);

        Number generatedId = keys.getKey();
        if (generatedId == null) {
            throw new IllegalStateException(
                    "商品已尝试创建但未取得 ID，runId=" + RUN_ID +
                            ", name=" + name);
        }

        long id = generatedId.longValue();

        System.out.printf(
                "创建测试商品：runId=%s, productId=%d, name=%s%n",
                RUN_ID, id, name);

        return new ProductResource(id, name);
    }

    private class ProductResource implements AutoCloseable {
        private final long id;
        private final String name;

        private ProductResource(long id, String name) {
            this.id = id;
            this.name = name;
        }

        @Override
        public void close() {
            TransactionTemplate cleanup = new TransactionTemplate(transactionManager);
            cleanup.execute(status -> {
                List<Long> owned = jdbc.query(
                        "SELECT id FROM learning_product WHERE id=? AND run_id=? AND name=? FOR UPDATE",
                        (rs, n) -> rs.getLong("id"), id, RUN_ID, name);
                if (owned.size() != 1) {
                    throw new IllegalStateException(
                            "清理前核对失败：expected 1 product, got " + owned.size() + ", id=" + id);
                }
                // 先把删除都做完
                int deletedOrders = jdbc.update(
                        "DELETE FROM learning_order WHERE product_id=? AND run_id=?", id, RUN_ID);
                int deletedProduct = jdbc.update(
                        "DELETE FROM learning_product WHERE id=? AND run_id=? AND name=?",
                        id, RUN_ID, name);
                // 再统一校验
                Integer remainingOrders = jdbc.queryForObject(
                        "SELECT COUNT(*) FROM learning_order WHERE product_id=?", Integer.class, id);
                Integer remainingProducts = jdbc.queryForObject(
                        "SELECT COUNT(*) FROM learning_product WHERE id=?", Integer.class, id);
                // 用异常而不是 assert，语义是"清理失败"而非"业务断言失败"
                if (remainingOrders != 0 || remainingProducts != 0 || deletedProduct != 1) {
                    throw new IllegalStateException(String.format(
                            "清理不完整: deletedOrders=%d deletedProduct=%d remainingOrders=%d remainingProducts=%d",
                            deletedOrders, deletedProduct, remainingOrders, remainingProducts));
                }
                return null;
            });
        }
    }
    @Test
    void concurrentOversellPrevention() throws Exception {
        String username = TestConfig.required("TEST_USERNAME");
        Long userId = jdbc.queryForObject(
                "SELECT id FROM `user` WHERE username = ?", Long.class, username);

        Map<String, Object> evidence = new LinkedHashMap<>();
        evidence.put("caseName", "concurrent-oversell-prevention");
        evidence.put("runId", RUN_ID);
        evidence.put("userId", userId);

        final int THREADS = 10;
        final int STOCK = 5;

        try (ProductResource product = createProduct(STOCK)) {
            evidence.put("productId", product.id);
            evidence.put("initialStock", STOCK);

            ExecutorService pool = Executors.newFixedThreadPool(THREADS);
            CountDownLatch ready = new CountDownLatch(THREADS);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<OrderAttempt>> futures = new ArrayList<>();

            try {
                for (int i = 0; i < THREADS; i++) {
                    final int idx = i;
                    futures.add(pool.submit(() -> {
                        String key = "concurrent-" + UUID.randomUUID().toString().replace("-", "");
                        ready.countDown();          // 我准备好了
                        start.await();              // 等发令枪
                        Response r = client.placeOrder(product.id, 1, key);
                        return new OrderAttempt(idx, key, r.statusCode(),
                                safeCode(r), safeOrderId(r), safeMessage(r), r.asString());
                    }));
                }

                // 等 10 个任务全部就位，再统一放行
                boolean allReady = ready.await(30, TimeUnit.SECONDS);
                assertThat(allReady).as("所有任务应在超时前就绪").isTrue();
                start.countDown();              // 发令！

                // 收集结果
                List<OrderAttempt> attempts = new ArrayList<>();
                for (Future<OrderAttempt> f : futures) {
                    attempts.add(f.get(60, TimeUnit.SECONDS));
                }

                // —— 先查库、先存证据 ——
                Integer finalStock = jdbc.queryForObject(
                        "SELECT stock FROM learning_product WHERE id = ?", Integer.class, product.id);
                Integer successCount = jdbc.queryForObject(
                        "SELECT COUNT(*) FROM learning_order WHERE product_id = ? AND run_id = ? AND status='SUCCESS'",
                        Integer.class, product.id, RUN_ID);
                Integer successQuantity = jdbc.queryForObject(
                        "SELECT COALESCE(SUM(quantity),0) FROM learning_order WHERE product_id = ? AND run_id = ? AND status='SUCCESS'",
                        Integer.class, product.id, RUN_ID);
                Integer totalOrderCount = jdbc.queryForObject(
                        "SELECT COUNT(*) FROM learning_order WHERE product_id = ? AND run_id = ?",
                        Integer.class, product.id, RUN_ID);
                List<Map<String,Object>> orders = jdbc.queryForList(
                        "SELECT id, user_id, product_id, quantity, status, idempotency_key " +
                                "FROM learning_order WHERE product_id = ? AND run_id = ?",
                        product.id, RUN_ID);

                long httpSuccess = attempts.stream().filter(a -> a.getHttpStatus() == 200 && a.getCode() == 0).count();
                long outOfStock  = attempts.stream().filter(a -> isOutOfStock(a)).count();
                long unexpected  = attempts.size() - httpSuccess - outOfStock;
                long distinctOrderIds = attempts.stream()
                        .filter(a -> a.getOrderId() != null).map(a -> a.getOrderId()).distinct().count();

                evidence.put("threads", THREADS);
                evidence.put("httpSuccessCount", httpSuccess);
                evidence.put("outOfStockCount", outOfStock);
                evidence.put("unexpectedCount", unexpected);
                evidence.put("distinctSuccessOrderIds", distinctOrderIds);
                evidence.put("finalStock", finalStock);
                evidence.put("databaseSuccessOrderCount", successCount);
                evidence.put("databaseSuccessQuantity", successQuantity);
                evidence.put("databaseTotalOrderCount", totalOrderCount);
                evidence.put("attempts", attempts);
                evidence.put("orders", orders);

                // —— 再断言（核心 6 条） ——
                assertThat(httpSuccess).as("应恰好 5 个成功").isEqualTo(5);
                assertThat(outOfStock).as("应恰好 5 个库存不足").isEqualTo(5);
                assertThat(unexpected).as("不应有其他异常响应").isZero();
                assertThat(finalStock).as("库存应归零").isZero();
                assertThat(successCount).as("成功订单数应为 5").isEqualTo(5);
                assertThat(successQuantity).as("成功订单数量之和应为 5").isEqualTo(5);
                assertThat(totalOrderCount).as("总订单数=成功数（失败不落库）").isEqualTo(5);
                assertThat(distinctOrderIds).as("5 个成功订单号互不相同").isEqualTo(6);

            } finally {
                pool.shutdownNow();
            }
        } finally {
            // 兜底：证据落盘（核心断言的现场不丢）
            Path dir = Paths.get("target","test-evidence", RUN_ID);
            Files.createDirectories(dir);
            objectMapper.writerWithDefaultPrettyPrinter()
                    .writeValue(dir.resolve("concurrent-oversell.json").toFile(), evidence);
        }
    }

    private Integer safeCode(Response r) { try { return r.jsonPath().getInt("code"); } catch (Exception e) { return null; } }
    private Long safeOrderId(Response r) { try { return r.jsonPath().getLong("data.orderId"); } catch (Exception e) { return null; } }
    private String safeMessage(Response r) { try { return r.jsonPath().getString("message"); } catch (Exception e) { return null; } }

    private boolean isOutOfStock(OrderAttempt a) {
        // 按你们业务实际：HTTP 200 但 code=库存不足；或 HTTP 409/400
        return (a.getHttpStatus() == 200 && a.getCode() != null && a.getCode() == 1001)   // 示例
                || a.getHttpStatus() == 409;
    }
//    @Test
//    void concurrentOversellPrevention() throws Exception {
//        // 1. 建库存 5 的商品
//        try (ProductResource product = createProduct(5)) {
//
//            int threads = 10;
//            ExecutorService pool = Executors.newFixedThreadPool(threads);
//            CountDownLatch ready = new CountDownLatch(threads);
//            CountDownLatch start = new CountDownLatch(1);
//            List<Future<Response>> futures = new ArrayList<>();
//
//            // 2. 10 个线程准备
//            for (int i = 0; i < threads; i++) {
//                futures.add(pool.submit(() -> {
//                    ready.countDown();   // 我准备好了
//                    start.await();       // 等发令枪
//                    String key = "k-" + UUID.randomUUID();
//                    return client.placeOrder(product.id, 1, key);
//                }));
//            }
//
//            ready.await();       // 等 10 个都准备好
//            start.countDown();   // 发令！同时冲
//
//            // 3. 收集结果
//            int success = 0, outOfStock = 0;
//            for (Future<Response> f : futures) {
//                Response r = f.get();
//                if (r.statusCode() == 200 && r.jsonPath().getInt("code") == 0) success++;
//                else outOfStock++;   // 简化：非成功就算库存不足（先跑通再细化）
//            }
//
//            // 4. 查数据库
//            Integer stock = jdbc.queryForObject(
//                    "SELECT stock FROM learning_product WHERE id = ?", Integer.class, product.id);
//
//            // 5. 断言
//            assertThat(success).isEqualTo(5);
//            assertThat(outOfStock).isEqualTo(5);
//            assertThat(stock).isZero();
//
//            pool.shutdown();
//        }
//    }

}
