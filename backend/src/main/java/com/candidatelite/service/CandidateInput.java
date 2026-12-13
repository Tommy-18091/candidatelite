package com.candidatelite.service;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Validated and normalised candidate fields from the create/edit form. */
public record CandidateInput(String firstName, String lastName, String email, String phone,
                             int yearsOfExperience, List<String> skills, String currentCompany,
                             String location, String notes, UUID teamId, Set<UUID> jobIds) {
}
