package com.candidatelite.service;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.candidatelite.entity.ApplicationStatus;
import com.candidatelite.entity.Candidate;
import com.candidatelite.entity.JobStatus;

/** Response shapes for candidates. {@code createdByName} is looked up in the control plane. */
public final class CandidateViews {

    private CandidateViews() {
    }

    /** One row of the candidate list. */
    public record Summary(UUID id, String firstName, String lastName, String email, String phone,
                          int yearsOfExperience, List<String> skills, String currentCompany, String location,
                          UUID teamId, String teamName, String createdByName, Instant createdAt) {

        static Summary of(Candidate c, Map<UUID, String> names) {
            return new Summary(c.getId(), c.getFirstName(), c.getLastName(), c.getEmail(), c.getPhone(),
                    c.getYearsOfExperience(), c.getSkills(), c.getCurrentCompany(), c.getLocation(),
                    c.getTeam().getId(), c.getTeam().getName(), names.get(c.getCreatedBy()), c.getCreatedAt());
        }
    }

    /** The candidate's application to one job. */
    public record Application(UUID jobId, String jobTitle, JobStatus jobStatus, ApplicationStatus status,
                              Instant updatedAt) {
    }

    /** Everything about one candidate, for the view/edit page. */
    public record Detail(UUID id, String firstName, String lastName, String email, String phone,
                         int yearsOfExperience, List<String> skills, String currentCompany, String location,
                         String notes, UUID teamId, String teamName, List<Application> applications,
                         String createdByName, Instant createdAt, Instant updatedAt) {

        static Detail of(Candidate c, Map<UUID, String> names) {
            List<Application> apps = c.getApplications().stream()
                    .map(a -> new Application(a.getJob().getId(), a.getJob().getTitle(), a.getJob().getStatus(),
                            a.getStatus(), a.getUpdatedAt()))
                    .sorted(Comparator.comparing(Application::jobTitle, String.CASE_INSENSITIVE_ORDER))
                    .toList();
            return new Detail(c.getId(), c.getFirstName(), c.getLastName(), c.getEmail(), c.getPhone(),
                    c.getYearsOfExperience(), c.getSkills(), c.getCurrentCompany(), c.getLocation(), c.getNotes(),
                    c.getTeam().getId(), c.getTeam().getName(), apps, names.get(c.getCreatedBy()),
                    c.getCreatedAt(), c.getUpdatedAt());
        }
    }
}
