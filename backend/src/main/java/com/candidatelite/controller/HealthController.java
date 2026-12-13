package com.candidatelite.controller;

import java.util.Map;

import org.hibernate.SessionFactory;

import com.candidatelite.dispatcher.ApiRequest;
import com.candidatelite.dispatcher.ApiResponse;
import com.candidatelite.factory.ControllerFactory;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Liveness plus a control-plane connectivity check. Reveals nothing about configuration. */
public class HealthController implements ControllerFactory.Registrar {

    private static final Logger LOG = LoggerFactory.getLogger(HealthController.class);

    private final SessionFactory controlPlane;

    public HealthController(SessionFactory controlPlane) {
        this.controlPlane = controlPlane;
    }

    @Override
    public void registerTo(ControllerFactory.Builder builder) {
        builder.register("health.get", this::health);
    }

    ApiResponse health(ApiRequest request) {
        try {
            controlPlane.inTransaction(s -> s.createNativeQuery("SELECT 1", Integer.class).getSingleResult());
            return ApiResponse.ok(Map.of("status", "UP"));
        } catch (RuntimeException e) {
            LOG.error("Health check failed: database is not reachable", e);
            return new ApiResponse(503, Map.of("data", Map.of("status", "DOWN")));
        }
    }
}
