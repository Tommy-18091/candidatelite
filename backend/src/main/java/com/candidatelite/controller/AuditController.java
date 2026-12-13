package com.candidatelite.controller;

import com.candidatelite.dispatcher.ApiRequest;
import com.candidatelite.dispatcher.ApiResponse;
import com.candidatelite.factory.ControllerFactory;
import com.candidatelite.service.AuditService;

/** Read-only audit log of the active organization (ADMIN, see security.xml). */
public class AuditController implements ControllerFactory.Registrar {

    private final AuditService audit;

    public AuditController(AuditService audit) {
        this.audit = audit;
    }

    @Override
    public void registerTo(ControllerFactory.Builder builder) {
        builder.register("audit.list", this::list);
    }

    ApiResponse list(ApiRequest request) {
        int page = request.intQueryParam("page", 0, 0, 10_000);
        int size = request.intQueryParam("size", 25, 1, 100);
        return ApiResponse.ok(audit.list(request.tenantId(), page, size));
    }
}
