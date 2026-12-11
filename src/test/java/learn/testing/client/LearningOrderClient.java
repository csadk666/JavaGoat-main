package learn.testing.client;

import io.restassured.filter.session.SessionFilter;
import io.restassured.response.Response;

import static io.restassured.RestAssured.given;

public class LearningOrderClient {

    private final String baseUri;
    private final SessionFilter session;

    public LearningOrderClient(int port, SessionFilter session) {
        this.baseUri = "http://localhost:" + port;
        this.session = session;
    }

    public Response placeOrder(long productId, int quantity, String key) {
        return given()
                .baseUri(baseUri)
                .filter(session)
                .redirects().follow(false)
                .header("Idempotency-Key", key)
                .contentType("application/x-www-form-urlencoded")
                .formParam("productId", productId)
                .formParam("quantity", quantity)
                .when()
                .post("/learning/orders");
    }
}