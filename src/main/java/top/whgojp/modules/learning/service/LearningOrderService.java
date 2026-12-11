package top.whgojp.modules.learning.service;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import top.whgojp.modules.learning.repository.LearningProductRepository;

import java.util.List;

@Service
public class LearningOrderService {

    private final JdbcTemplate jdbc;
    private final LearningProductRepository products;
    private final TransactionTemplate transaction;

    public LearningOrderService(
            JdbcTemplate jdbc,
            LearningProductRepository products,
            PlatformTransactionManager transactionManager) {

        this.jdbc = jdbc;
        this.products = products;

        this.transaction = new TransactionTemplate(transactionManager);

        // 每次下单使用独立事务。
        this.transaction.setPropagationBehavior(
                TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        this.transaction.setIsolationLevel(
                TransactionDefinition.ISOLATION_READ_COMMITTED);

        this.transaction.setTimeout(10);
    }

    public OrderResult placeOrder(
            long userId,
            long productId,
            int quantity,
            String idempotencyKey) {

        validate(userId, productId, quantity, idempotencyKey);

        try {
            return transaction.execute(status -> {
                // 1. 锁定商品，返回商品所属的测试 runId。
                String runId = products.lockProduct(productId);

                // 2. 检查该用户是否已经使用这个键。
                OrderResult existing = findOrder(userId, idempotencyKey);

                if (existing != null) {
                    return checkSameRequest(existing, productId, quantity);
                }

                // 3. 库存足够时才扣减。
                if (!products.deductStock(productId, quantity)) {
                    throw new InsufficientStockException();
                }

                // 4. 创建订单。失败时，前面的库存扣减一起回滚。
                jdbc.update(
                        "INSERT INTO learning_order "
                                + "(run_id, user_id, product_id, quantity, "
                                + "idempotency_key, status) "
                                + "VALUES (?, ?, ?, ?, ?, ?)",
                        runId,
                        userId,
                        productId,
                        quantity,
                        idempotencyKey,
                        "SUCCESS");

                OrderResult created = findOrder(userId, idempotencyKey);

                if (created == null) {
                    throw new IllegalStateException("订单写入后查询为空");
                }

                return created;
            });

        } catch (DuplicateKeyException duplicate) {
            /*
             * 同用户、同键并发购买不同商品时，
             * 商品锁不同，但数据库唯一约束仍会阻止重复订单。
             *
             * 到达这里时，上一个事务已经回滚，库存也已恢复。
             * 在新的事务中读取胜出的订单并检查参数。
             */
            return transaction.execute(status -> {
                OrderResult existing = findOrder(userId, idempotencyKey);

                if (existing == null) {
                    throw duplicate;
                }

                return checkSameRequest(existing, productId, quantity);
            });
        }
    }

    private OrderResult findOrder(long userId, String key) {
        List<OrderResult> rows = jdbc.query(
                "SELECT id, product_id, quantity, status "
                        + "FROM learning_order "
                        + "WHERE user_id = ? AND idempotency_key = ? "
                        + "FOR UPDATE",
                (rs, rowNum) -> new OrderResult(
                        rs.getLong("id"),
                        rs.getLong("product_id"),
                        rs.getInt("quantity"),
                        rs.getString("status")),
                userId,
                key);

        return rows.isEmpty() ? null : rows.get(0);
    }

    private OrderResult checkSameRequest(
            OrderResult existing,
            long productId,
            int quantity) {

        if (existing.getProductId() != productId
                || existing.getQuantity() != quantity) {
            throw new IdempotencyConflictException();
        }

        return existing;
    }

    private void validate(
            long userId,
            long productId,
            int quantity,
            String key) {

        if (userId <= 0 || productId <= 0) {
            throw new IllegalArgumentException("用户和商品 ID 必须大于 0");
        }

        if (quantity <= 0) {
            throw new IllegalArgumentException("购买数量必须大于 0");
        }

        // 与数据库 ASCII、长度 64 的定义保持一致。
        if (key == null || !key.matches("[A-Za-z0-9_-]{1,64}")) {
            throw new IllegalArgumentException(
                    "幂等键只能包含字母、数字、下划线、短横线，长度为 1–64");
        }
    }

    public static class OrderResult {

        private final long orderId;
        private final long productId;
        private final int quantity;
        private final String status;

        public OrderResult(
                long orderId,
                long productId,
                int quantity,
                String status) {
            this.orderId = orderId;
            this.productId = productId;
            this.quantity = quantity;
            this.status = status;
        }

        public long getOrderId() {
            return orderId;
        }

        public long getProductId() {
            return productId;
        }

        public int getQuantity() {
            return quantity;
        }

        public String getStatus() {
            return status;
        }
    }

    public static class IdempotencyConflictException
            extends RuntimeException {

        public IdempotencyConflictException() {
            super("同一幂等键的请求参数不同");
        }
    }

    public static class InsufficientStockException
            extends RuntimeException {

        public InsufficientStockException() {
            super("库存不足");
        }
    }
}