package com.candidatelite.service;

import java.util.UUID;

/** A team as listed in the UI. {@code memberCount} = recruiters in the team. */
public record TeamView(UUID id, String name, long memberCount) {
}
