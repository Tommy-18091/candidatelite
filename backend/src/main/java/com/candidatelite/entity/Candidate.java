package com.candidatelite.entity;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

/**
 * A candidate record in one company schema (candidates never log in, D-100). Table {@code candidates}.
 * The job applications are owned by the candidate: they are saved and deleted with it.
 */
@Entity
@Table(name = "candidates")
public class Candidate {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "first_name", nullable = false, length = 60)
    private String firstName;

    @Column(name = "last_name", nullable = false, length = 60)
    private String lastName;

    @Column(name = "email", nullable = false, length = 254)
    private String email;

    @Column(name = "phone", length = 20)
    private String phone;

    @Column(name = "years_of_experience", nullable = false)
    private short yearsOfExperience;

    /** Lower-case, distinct (D-109). PostgreSQL text[]. */
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "skills", nullable = false, columnDefinition = "text[]")
    private String[] skills = new String[0];

    @Column(name = "current_company", length = 100)
    private String currentCompany;

    @Column(name = "location", length = 100)
    private String location;

    @Column(name = "notes", length = 2000)
    private String notes;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "team_id", nullable = false)
    private Team team;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @OneToMany(mappedBy = "candidate", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<CandidateJob> applications = new ArrayList<>();

    protected Candidate() {
    }

    public Candidate(UUID createdBy) {
        this.id = UUID.randomUUID();
        this.createdBy = createdBy;
    }

    @PrePersist
    void prePersist() {
        createdAt = Instant.now();
        updatedAt = createdAt;
    }

    @PreUpdate
    void preUpdate() {
        updatedAt = Instant.now();
    }

    /** Copies the editable fields (already validated and normalised). */
    public void apply(String firstName, String lastName, String email, String phone, int yearsOfExperience,
                      List<String> skills, String currentCompany, String location, String notes, Team team) {
        this.firstName = firstName;
        this.lastName = lastName;
        this.email = email;
        this.phone = phone;
        this.yearsOfExperience = (short) yearsOfExperience;
        this.skills = skills.toArray(String[]::new);
        this.currentCompany = currentCompany;
        this.location = location;
        this.notes = notes;
        this.team = team;
        this.updatedAt = Instant.now(); // also changes when only the applications change
    }

    public Optional<CandidateJob> application(UUID jobId) {
        return applications.stream().filter(a -> a.getJob().getId().equals(jobId)).findFirst();
    }

    public void addApplication(Job job, UUID createdBy) {
        applications.add(new CandidateJob(this, job, createdBy));
    }

    /** Removes applications whose job is not in {@code keepJobIds}. */
    public void retainApplications(Set<UUID> keepJobIds) {
        applications.removeIf(a -> !keepJobIds.contains(a.getJob().getId()));
    }

    public UUID getId() { return id; }
    public String getFirstName() { return firstName; }
    public String getLastName() { return lastName; }
    public String getEmail() { return email; }
    public String getPhone() { return phone; }
    public int getYearsOfExperience() { return yearsOfExperience; }
    public List<String> getSkills() { return List.of(skills); }
    public String getCurrentCompany() { return currentCompany; }
    public String getLocation() { return location; }
    public String getNotes() { return notes; }
    public Team getTeam() { return team; }
    public UUID getCreatedBy() { return createdBy; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public List<CandidateJob> getApplications() { return applications; }
}
