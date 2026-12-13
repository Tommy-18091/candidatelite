package com.candidatelite.factory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import com.candidatelite.dispatcher.ApiResponse;
import com.candidatelite.exception.ApiException;

class ControllerFactoryTest {

    @Test
    void resolvesRegisteredOperations() throws Exception {
        ControllerFactory f = ControllerFactory.builder()
                .register("a.op", req -> ApiResponse.ok("A"))
                .build();
        assertEquals(200, f.resolve("a.op").handle(null).status());
    }

    @Test
    void unknownOperationIs404() {
        ControllerFactory f = ControllerFactory.builder().build();
        ApiException e = assertThrows(ApiException.class, () -> f.resolve("missing"));
        assertEquals(404, e.status());
        assertThrows(ApiException.class, () -> f.resolve(null));
    }

    @Test
    void duplicateRegistrationFailsFast() {
        ControllerFactory.Builder b = ControllerFactory.builder().register("x", req -> null);
        assertThrows(IllegalStateException.class, () -> b.register("x", req -> null));
    }
}
