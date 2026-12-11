package learn.testing.client;

import io.restassured.response.Response;



import static io.restassured.RestAssured.given;


public class TicketClient {

    private final String base;
    private final String sessionId;

    public TicketClient(String base, String sessionId) {
        this.base = base;
        this.sessionId = sessionId;
    }
    public Response createTicket(String title, String content){
        return given()
                .baseUri(base)
                .cookie("JSESSIONID", sessionId)
                .redirects().follow(false)
                .contentType("application/x-www-form-urlencoded")
                .formParam("title", title)
                .formParam("content", content)
                .formParam("category", "general")
                .formParam("priority", "medium")
                .when()
                .post("/tickets/create")
                .then().extract().response();
    }
    public Response assignTicket(int ticketId,String assignee){
        return given()
                .baseUri(base)
                .cookie("JSESSIONID", sessionId)
                .redirects().follow(false)
                .queryParam("assignee",assignee)
                .when().get("/tickets/{id}/assign",ticketId)
                .then().extract().response();
    }
}
