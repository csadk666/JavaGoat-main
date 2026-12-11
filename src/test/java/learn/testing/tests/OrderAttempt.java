package learn.testing.tests;

public class OrderAttempt {
    private int idx;
    private String key;
    private int httpStatus;
    private Integer code;
    private Long orderId;
    private String message;
    private String rawBody;

    // 全参构造方法
    public OrderAttempt(int idx, String key, int httpStatus, Integer code,
                        Long orderId, String message, String rawBody) {
        this.idx = idx;
        this.key = key;
        this.httpStatus = httpStatus;
        this.code = code;
        this.orderId = orderId;
        this.message = message;
        this.rawBody = rawBody;
    }

    // Getter 方法
    public int getIdx() { return idx; }
    public String getKey() { return key; }
    public int getHttpStatus() { return httpStatus; }
    public Integer getCode() { return code; }
    public Long getOrderId() { return orderId; }
    public String getMessage() { return message; }
    public String getRawBody() { return rawBody; }

    // 推荐重写 toString 方法，方便日志打印
    @Override
    public String toString() {
        return "OrderAttempt{" +
                "idx=" + idx +
                ", key='" + key + '\'' +
                ", httpStatus=" + httpStatus +
                ", code=" + code +
                ", orderId=" + orderId +
                ", message='" + message + '\'' +
                ", rawBody='" + rawBody + '\'' +
                '}';
    }
}