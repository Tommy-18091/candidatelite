package com.candidatelite.controller;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.candidatelite.dispatcher.ApiRequest;
import com.candidatelite.dispatcher.ApiResponse;
import com.candidatelite.factory.ControllerFactory;
import com.candidatelite.security.InputValidator;
import com.candidatelite.service.Actor;
import com.candidatelite.service.RecruiterService;

/** HR's recruiter management for the active company (HR only, enforced by security.xml). */
public class OrganizationController implements ControllerFactory.Registrar {

    /** New recruiter: account details, a temporary password, and at least one team. */
    public record AddRecruiterRequest(String email, String username, String fullName, String temporaryPassword,
                                      List<String> teamIds) {
    }

    public record TeamsRequest(List<String> teamIds) {
    }

    private final RecruiterService recruiters;

    public OrganizationController(RecruiterService recruiters) {
        this.recruiters = recruiters;
    }

    @Override
    public void registerTo(ControllerFactory.Builder builder) {
        builder.register("org.members.list", this::list)
               .register("org.members.add", this::add)
               .register("org.members.teams", this::teams);
    }

    ApiResponse list(ApiRequest request) {
        return ApiResponse.ok(recruiters.list(Actor.current()));
    }

    ApiResponse add(ApiRequest request) throws Exception {
        AddRecruiterRequest body = request.bodyAs(AddRecruiterRequest.class);
        InputValidator v = new InputValidator();
        String email = v.email("email", body.email());
        String username = v.username("username", body.username());
        String fullName = v.text("fullName", body.fullName(), 1, 100);
        String password = v.newPassword("temporaryPassword", body.temporaryPassword(), username);
        Set<UUID> teamIds = requiredTeams(v, body.teamIds());
        v.throwIfInvalid();
        return ApiResponse.created(recruiters.create(Actor.current(),
                new RecruiterService.CreateCommand(email, username, fullName, password, teamIds)));
    }

    ApiResponse teams(ApiRequest request) throws Exception {
        UUID userId = CandidateController.id(request, "userId");
        TeamsRequest body = request.bodyAs(TeamsRequest.class);
        InputValidator v = new InputValidator();
        Set<UUID> teamIds = requiredTeams(v, body.teamIds());
        v.throwIfInvalid();
        return ApiResponse.ok(recruiters.setTeams(Actor.current(), userId, teamIds));
    }

    private static Set<UUID> requiredTeams(InputValidator v, List<String> raw) {
        Set<UUID> ids = v.uuids("teamIds", raw);
        if (raw == null || raw.isEmpty()) {
            v.uuid("teamIds", null); // records "Required"
        }
        return ids;
    }
}
