package com.candidatelite.api;

import static org.hamcrest.Matchers.equalTo;

import org.junit.jupiter.api.Test;

/** GET /api/health and how unknown or wrong requests are answered. */
class HealthAndRoutingApiSpec {

    private final Api.Client anonymous = new Api.Client();

    @Test
    void healthCheckSaysUpWithoutLogin() {
        anonymous.get("/api/health").then().statusCode(200).body("data.status", equalTo("UP"));
    }

    @Test
    void unknownEndpointReturns404() {
        anonymous.get("/api/admin/secrets").then().statusCode(404).body("error.code", equalTo("NOT_FOUND"));
    }

    @Test
    void wrongHttpMethodReturns405() {
        anonymous.request().delete("/api/health").then().statusCode(405).body("error.code", equalTo("METHOD_NOT_ALLOWED"));
    }

    @Test
    void protectedEndpointWithoutLoginReturns401() {
        anonymous.get("/api/candidates").then().statusCode(401).body("error.code", equalTo("UNAUTHENTICATED"));
    }
}
