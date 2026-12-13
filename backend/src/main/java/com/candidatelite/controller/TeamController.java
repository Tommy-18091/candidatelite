package com.candidatelite.controller;

import com.candidatelite.dispatcher.ApiRequest;
import com.candidatelite.dispatcher.ApiResponse;
import com.candidatelite.factory.ControllerFactory;
import com.candidatelite.security.InputValidator;
import com.candidatelite.service.Actor;
import com.candidatelite.service.TeamService;

/** Teams: HR and recruiters may list and create (D-106). */
public class TeamController implements ControllerFactory.Registrar {

    public record TeamRequest(String name) {
    }

    private final TeamService teams;

    public TeamController(TeamService teams) {
        this.teams = teams;
    }

    @Override
    public void registerTo(ControllerFactory.Builder builder) {
        builder.register("teams.list", this::list)
               .register("teams.create", this::create);
    }

    ApiResponse list(ApiRequest request) {
        return ApiResponse.ok(teams.list(Actor.current()));
    }

    ApiResponse create(ApiRequest request) throws Exception {
        TeamRequest body = request.bodyAs(TeamRequest.class);
        InputValidator v = new InputValidator();
        String name = v.text("name", body.name(), 2, 60);
        v.throwIfInvalid();
        return ApiResponse.created(teams.create(Actor.current(), name));
    }
}
