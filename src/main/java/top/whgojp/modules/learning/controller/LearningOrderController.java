package top.whgojp.modules.learning.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import top.whgojp.common.desk.DeskUsers;
import top.whgojp.common.utils.R;
import top.whgojp.modules.learning.service.LearningOrderService;
import top.whgojp.modules.system.entity.User;
import top.whgojp.modules.system.service.UserService;

@RestController
@RequestMapping("/learning/orders")
public class LearningOrderController {

    private final LearningOrderService orders;
    private final UserService users;

    public LearningOrderController(
            LearningOrderService orders,
            UserService users) {
        this.orders = orders;
        this.users = users;
    }

    @PostMapping
    public ResponseEntity<R> create(
            @RequestParam long productId,
            @RequestParam int quantity,
            @RequestHeader("Idempotency-Key") String idempotencyKey) {

        // 用户 ID 来自当前登录身份，而非客户端提交的参数。
        User current = DeskUsers.current(users);

        if (current == null || current.getId() == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(R.error(401, "请先登录"));
        }

        LearningOrderService.OrderResult result = orders.placeOrder(
                current.getId().longValue(),
                productId,
                quantity,
                idempotencyKey);

        return ResponseEntity.ok(R.ok().setData(result));
    }

    @ExceptionHandler(
            LearningOrderService.IdempotencyConflictException.class)
    public ResponseEntity<R> handleIdempotencyConflict(
            LearningOrderService.IdempotencyConflictException error) {

        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(R.error(409, error.getMessage())
                        .put("error", "IDEMPOTENCY_CONFLICT"));
    }

    @ExceptionHandler(
            LearningOrderService.InsufficientStockException.class)
    public ResponseEntity<R> handleInsufficientStock(
            LearningOrderService.InsufficientStockException error) {

        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(R.error(409, error.getMessage())
                        .put("error", "INSUFFICIENT_STOCK"));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<R> handleInvalidRequest(
            IllegalArgumentException error) {

        return ResponseEntity.badRequest()
                .body(R.error(400, error.getMessage())
                        .put("error", "INVALID_REQUEST"));
    }
}