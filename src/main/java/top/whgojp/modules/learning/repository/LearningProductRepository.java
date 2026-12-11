package top.whgojp.modules.learning.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class LearningProductRepository {

    private final JdbcTemplate jdbc;

    public LearningProductRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * 锁住目标商品，必须由外层事务调用。
     * 返回商品所属 runId；不存在时抛出异常。
     */
    public String lockProduct(long productId) {
        List<String> rows = jdbc.query(
                "SELECT run_id FROM learning_product WHERE id = ? FOR UPDATE",
                (rs, rowNum) -> rs.getString("run_id"),
                productId);

        if (rows.isEmpty()) {
            throw new IllegalArgumentException(
                    "商品不存在，productId=" + productId);
        }

        return rows.get(0);
    }

    /**
     * 条件扣库存：
     * true 表示扣减成功，false 表示库存不足或商品不存在。
     */
    public boolean deductStock(long productId, int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("购买数量必须大于 0");
        }

        int updated = jdbc.update(
                "UPDATE learning_product "
                        + "SET stock = stock - ? "
                        + "WHERE id = ? AND stock >= ?",
                quantity,
                productId,
                quantity);

        return updated == 1;
    }
}