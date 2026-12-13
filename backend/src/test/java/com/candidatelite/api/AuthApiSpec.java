package com.candidatelite.api;

import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.Map;

import org.junit.jupiter.api.Test;

/** POST /api/auth/signup, /login, /logout, /change-password and GET /api/auth/me. */
class AuthApiSpec {

    @Test
    void signupCreatesTheCompanyAndSignsTheHrUserIn() {
        String s = Api.suffix();
        Api.Client c = new Api.Client();
        c.post("/api/auth/signup", Api.signup("hr_" + s, "hr_" + s + "@api.test", "test_" + s + " Signup"))
                .then().statusCode(201)
                .body("data.user.email", equalTo("hr_" + s + "@api.test"))
                .body("data.activeTenant.role", equalTo("ADMIN"))
                .body("data.csrfToken", notNullValue())
                .body("data.user", not(hasKey("passwordHash")));
        c.get("/api/auth/me").then().statusCode(200).body("data.user.username", equalTo("hr_" + s));
    }

    @Test
    void signupWithInvalidFieldsReturns400PerField() {
        new Api.Client().post("/api/auth/signup", Map.of("username", "x", "email", "not-an-email",
                        "fullName", "", "password", "short", "organizationName", "!"))
                .then().statusCode(400).body("error.code", equalTo("VALIDATION_FAILED"))
                .body("error.fields", hasKey("username")).body("error.fields", hasKey("email"))
                .body("error.fields", hasKey("password")).body("error.fields", hasKey("organizationName"));
    }

    @Test
    void signupWithAnEmailAlreadyInUseReturns409() {
        String s = Api.suffix();
        new Api.Client().post("/api/auth/signup", Api.signup("a_" + s, "dup_" + s + "@api.test", "test_" + s + " One"))
                .then().statusCode(201);
        new Api.Client().post("/api/auth/signup", Api.signup("b_" + s, "dup_" + s + "@api.test", "test_" + s + " Two"))
                .then().statusCode(409).body("error.code", equalTo("CONFLICT"));
    }

    @Test
    void loginWithTheRightPasswordStartsANewSession() {
        String s = Api.suffix();
        new Api.Client().post("/api/auth/signup", Api.signup("u_" + s, "u_" + s + "@api.test", "test_" + s + " Login"));
        Api.Client c = new Api.Client();
        c.get("/api/health");
        String before = c.sessionId();
        c.post("/api/auth/login", Api.login("u_" + s + "@api.test", Api.PASSWORD))
                .then().statusCode(200).body("data.user.username", equalTo("u_" + s)).body("data.csrfToken", notNullValue());
        assertNotEquals(before, c.sessionId(), "a new session id after login (no session fixation)");
        c.get("/api/auth/me").then().statusCode(200);
    }

    @Test
    void wrongPasswordAndUnknownEmailGetTheSame401() {
        String s = Api.suffix();
        new Api.Client().post("/api/auth/signup", Api.signup("w_" + s, "w_" + s + "@api.test", "test_" + s + " Wrong"));
        String wrongPassword = new Api.Client().post("/api/auth/login", Api.login("w_" + s + "@api.test", "Not-The-Password"))
                .then().statusCode(401).extract().path("error.message");
        new Api.Client().post("/api/auth/login", Api.login("nobody_" + s + "@api.test", "Not-The-Password"))
                .then().statusCode(401).body("error.message", equalTo(wrongPassword));
    }

    @Test
    void fiveWrongPasswordsLockTheAccount() {
        String s = Api.suffix();
        new Api.Client().post("/api/auth/signup", Api.signup("l_" + s, "l_" + s + "@api.test", "test_" + s + " Lock"));
        for (int i = 0; i < 5; i++) {
            new Api.Client().post("/api/auth/login", Api.login("l_" + s + "@api.test", "Wrong-" + i)).then().statusCode(401);
        }
        new Api.Client().post("/api/auth/login", Api.login("l_" + s + "@api.test", Api.PASSWORD))
                .then().statusCode(401);   // even the right password is refused while locked
    }

    @Test
    void logoutEndsTheSession() {
        Api.Client hr = Api.newCompany("Logout");
        hr.post("/api/auth/logout", Map.of()).then().statusCode(204);
        hr.get("/api/auth/me").then().statusCode(401).body("error.code", equalTo("UNAUTHENTICATED"));
    }

    @Test
    void forgedSessionCookieIsRejectedWith401() {
        new Api.Client().request().cookie("JSESSIONID", "0123456789ABCDEF0123456789ABCDEF").get("/api/auth/me")
                .then().statusCode(401).body("error.code", equalTo("UNAUTHENTICATED"));
    }

    @Test
    void changesWithoutTheCsrfTokenAreRefusedWith403() {
        Api.Client hr = Api.newCompany("Csrf");
        hr.requestWithoutCsrf().body("{\"name\":\"No token\"}").post("/api/teams")
                .then().statusCode(403).body("error.code", equalTo("CSRF_TOKEN_INVALID"));
    }

    @Test
    void malformedJsonAndUnknownFieldsReturn400() {
        new Api.Client().post("/api/auth/login", "{not json").then().statusCode(400).body("error.code", equalTo("MALFORMED_REQUEST"));
        new Api.Client().post("/api/auth/login", Map.of("email", "a@api.test", "password", "x", "role", "ADMIN"))
                .then().statusCode(400).body("error.code", equalTo("MALFORMED_REQUEST"));
    }

    @Test
    void changePasswordChecksTheCurrentPasswordFirst() {
        Api.Client hr = Api.newCompany("Password");
        hr.post("/api/auth/change-password", Map.of("currentPassword", "Not-It-At-All", "newPassword", Api.NEW_PASSWORD))
                .then().statusCode(400).body("error.fields", hasKey("currentPassword"));
        hr.post("/api/auth/change-password", Map.of("currentPassword", Api.PASSWORD, "newPassword", Api.NEW_PASSWORD))
                .then().statusCode(200).body("data.user.mustChangePassword", equalTo(false));
    }
}
