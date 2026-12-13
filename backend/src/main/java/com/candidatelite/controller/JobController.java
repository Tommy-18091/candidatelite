package com.candidatelite.controller;

import java.util.UUID;

import com.candidatelite.dispatcher.ApiRequest;
import com.candidatelite.dispatcher.ApiResponse;
import com.candidatelite.entity.JobStatus;
import com.candidatelite.factory.ControllerFactory;
import com.candidatelite.security.InputValidator;
import com.candidatelite.service.Actor;
import com.candidatelite.service.JobService;

/** Jobs: HR and recruiters list and create; only HR changes the status (security.xml). */
public class JobController implements ControllerFactory.Registrar {

    public record JobRequest(String title, String teamId) {
    }

    public record StatusRequest(String status) {
    }

    private final JobService jobs;

    public JobController(JobService jobs) {
        this.jobs = jobs;
    }

    @Override
    public void registerTo(ControllerFactory.Builder builder) {
        builder.register("jobs.list", this::list)
               .register("jobs.create", this::create)
               .register("jobs.status", this::status);
    }

    /** GET /api/jobs?teamId=&status= */
    ApiResponse list(ApiRequest request) {
        InputValidator v = new InputValidator();
        UUID teamId = v.optionalUuid("teamId", request.queryParam("teamId"));
        JobStatus status = v.optionalEnum("status", request.queryParam("status"), JobStatus.class);
        v.throwIfInvalid();
        return ApiResponse.ok(jobs.list(Actor.current(), teamId, status));
    }

    ApiResponse create(ApiRequest request) throws Exception {
        JobRequest body = request.bodyAs(JobRequest.class);
        InputValidator v = new InputValidator();
        String title = v.text("title", body.title(), 2, 100);
        UUID teamId = v.uuid("teamId", body.teamId());
        v.throwIfInvalid();
        return ApiResponse.created(jobs.create(Actor.current(), title, teamId));
    }

    ApiResponse status(ApiRequest request) throws Exception {
        UUID id = CandidateController.id(request, "id");
        StatusRequest body = request.bodyAs(StatusRequest.class);
        InputValidator v = new InputValidator();
        JobStatus status = v.enumValue("status", body.status(), JobStatus.class);
        v.throwIfInvalid();
        return ApiResponse.ok(jobs.setStatus(Actor.current(), id, status));
    }
}
