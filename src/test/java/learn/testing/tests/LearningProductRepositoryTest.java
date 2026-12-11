package learn.testing.tests;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import top.whgojp.modules.learning.repository.LearningProductRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@Tag("unit")
class LearningProductRepositoryTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);

    private final LearningProductRepository repository =
            new LearningProductRepository(jdbc);

    private static final String DEDUCT_SQL =
            "UPDATE learning_product "
                    + "SET stock = stock - ? "
                    + "WHERE id = ? AND stock >= ?";

    @Test
    void positiveQuantityReturnsTrueWhenOneRowUpdated() {
        when(jdbc.update(DEDUCT_SQL, 2, 100L, 2)).thenReturn(1);

        assertThat(repository.deductStock(100L, 2)).isTrue();

        verify(jdbc).update(DEDUCT_SQL, 2, 100L, 2);
    }

    @Test
    void returnsFalseWhenNoStockWasDeducted() {
        when(jdbc.update(DEDUCT_SQL, 2, 100L, 2)).thenReturn(0);

        assertThat(repository.deductStock(100L, 2)).isFalse();
    }

    @Test
    void zeroQuantityIsRejectedBeforeAccessingDatabase() {
        assertThatThrownBy(() -> repository.deductStock(100L, 0))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(jdbc);
    }

    @Test
    void negativeQuantityIsRejectedBeforeAccessingDatabase() {
        assertThatThrownBy(() -> repository.deductStock(100L, -1))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(jdbc);
    }
}