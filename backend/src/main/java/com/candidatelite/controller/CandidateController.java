package com.candidatelite.controller;

import java.util.List;
import java.util.UUID;

import com.candidatelite.dao.CandidateSearch;
import com.candidatelite.dispatcher.ApiRequest;
import com.candidatelite.dispatcher.ApiResponse;
import com.candidatelite.entity.ApplicationStatus;
import com.candidatelite.factory.ControllerFactory;
import com.candidatelite.security.InputValidator;
import com.candidatelite.service.Actor;
import com.candidatelite.service.CandidateInput;
import com.candidatelite.service.CandidateService;

/** HTTP mapping and validation for candidates. Roles per endpoint are in security.xml. */
public class CandidateController implements ControllerFactory.Registrar {

    /** Body of POST /api/candidates and PUT /api/candidates/{id}. */
    public record CandidateRequest(String firstName, String lastName, String email, String phone,
                                   Integer yearsOfExperience, List<String> skills, String currentCompany,
                                   String location, String notes, String teamId, List<String> jobIds) {
    }

    public record StatusRequest(String status) {
    }

    static final int MAX_EXPERIENCE = 60;

    private final CandidateService candidates;

    public CandidateController(CandidateService candidates) {
        this.candidates = candidates;
    }

    @Override
    public void registerTo(ControllerFactory.Builder builder) {
        builder.register("candidates.list", this::list)
               .register("candidates.get", this::get)
               .register("candidates.create", this::create)
               .register("candidates.update", this::update)
               .register("candidates.delete", this::delete)
               .register("candidates.applicationStatus", this::applicationStatus);
    }

    /** GET /api/candidates?name=&email=&phone=&location=&company=&skill=&minExp=&maxExp=&teamId=&jobId=&status=&page=&size= */
    ApiResponse list(ApiRequest request) {
        InputValidator v = new InputValidator();
        CandidateSearch criteria = new CandidateSearch(
                v.optionalText("name", request.queryParam("name"), 100),
                v.optionalText("email", request.queryParam("email"), 254),
                v.optionalText("phone", request.queryParam("phone"), 20),
                v.optionalText("location", request.queryParam("location"), 100),
                v.optionalText("company", request.queryParam("company"), 100),
                v.optionalSkill("skill", request.queryParam("skill")),
                v.optionalIntRange("minExp", request.queryParam("minExp"), 0, MAX_EXPERIENCE),
                v.optionalIntRange("maxExp", request.queryParam("maxExp"), 0, MAX_EXPERIENCE),
                v.optionalUuid("teamId", request.queryParam("teamId")),
                v.optionalUuid("jobId", request.queryParam("jobId")),
                v.optionalEnum("status", request.queryParam("status"), ApplicationStatus.class));
        v.throwIfInvalid();
        int page = request.intQueryParam("page", 0, 0, 100_000);
        int size = request.intQueryParam("size", 20, 1, 100);
        return ApiResponse.ok(candidates.search(Actor.current(), criteria, page, size));
    }

    ApiResponse get(ApiRequest request) {
        return ApiResponse.ok(candidates.get(Actor.current(), id(request, "id")));
    }

    ApiResponse create(ApiRequest request) throws Exception {
        return ApiResponse.created(candidates.create(Actor.current(), input(request)));
    }

    ApiResponse update(ApiRequest request) throws Exception {
        UUID id = id(request, "id");
        return ApiResponse.ok(candidates.update(Actor.current(), id, input(request)));
    }

    ApiResponse delete(ApiRequest request) {
        candidates.delete(Actor.current(), id(request, "id"));
        return ApiResponse.noContent();
    }

    ApiResponse applicationStatus(ApiRequest request) throws Exception {
        UUID id = id(request, "id");
        UUID jobId = id(request, "jobId");
        StatusRequest body = request.bodyAs(StatusRequest.class);
        InputValidator v = new InputValidator();
        ApplicationStatus status = v.enumValue("status", body.status(), ApplicationStatus.class);
        v.throwIfInvalid();
        return ApiResponse.ok(candidates.setApplicationStatus(Actor.current(), id, jobId, status));
    }

    private static CandidateInput input(ApiRequest request) throws Exception {
        CandidateRequest b = request.bodyAs(CandidateRequest.class);
        InputValidator v = new InputValidator();
        CandidateInput in = new CandidateInput(
                v.personName("firstName", b.firstName()),
                v.personName("lastName", b.lastName()),
                v.email("email", b.email()),
                v.optionalPhone("phone", b.phone()),
                orZero(v.intRange("yearsOfExperience", b.yearsOfExperience(), 0, MAX_EXPERIENCE)),
                v.skills("skills", b.skills()),
                v.optionalText("currentCompany", b.currentCompany(), 100),
                v.optionalText("location", b.location(), 100),
                v.optionalMultilineText("notes", b.notes(), 2000),
                v.uuid("teamId", b.teamId()),
                // every candidate applies for at least one job of their team (D-118)
                v.requiredUuids("jobIds", b.jobIds(), "Select at least one job"));
        v.throwIfInvalid();
        return in;
    }

    /** Path ids are validated like any input: a malformed id is a 404, not a 500. */
    static UUID id(ApiRequest request, String name) {
        InputValidator v = new InputValidator();
        UUID id = v.uuid(name, request.pathParam(name));
        if (id == null) {
            throw com.candidatelite.exception.ApiException.notFound("Not found");
        }
        return id;
    }

    private static int orZero(Integer value) {
        return value == null ? 0 : value;
    }
}
