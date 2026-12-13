package com.candidatelite.dao;

import java.util.Optional;
import java.util.UUID;

import org.hibernate.Session;

import com.candidatelite.entity.User;
import com.candidatelite.entity.UserStatus;

/** Persistence for {@link User}. Callers own the session and transaction. */
public class UserDao {

    public Optional<User> findById(Session s, UUID id) {
        return Optional.ofNullable(s.get(User.class, id));
    }

    /** Case-insensitive (uses the unique index on lower(email)). */
    public Optional<User> findByEmail(Session s, String email) {
        return s.createSelectionQuery("from User u where lower(u.email) = :e", User.class)
                .setParameter("e", email.toLowerCase(java.util.Locale.ROOT))
                .uniqueResultOptional();
    }

    public boolean usernameExists(Session s, String username) {
        return s.createSelectionQuery("select count(u) from User u where lower(u.username) = :v", Long.class)
                .setParameter("v", username.toLowerCase(java.util.Locale.ROOT))
                .getSingleResult() > 0;
    }

    public boolean emailExists(Session s, String email) {
        return s.createSelectionQuery("select count(u) from User u where lower(u.email) = :v", Long.class)
                .setParameter("v", email.toLowerCase(java.util.Locale.ROOT))
                .getSingleResult() > 0;
    }

    public Optional<UserStatus> findStatus(Session s, UUID id) {
        return s.createSelectionQuery("select u.status from User u where u.id = :id", UserStatus.class)
                .setParameter("id", id)
                .uniqueResultOptional();
    }

    /** id -> full name, for showing who created tenant rows (one query for a whole page). */
    public java.util.Map<UUID, String> fullNames(Session s, java.util.Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return java.util.Map.of();
        }
        java.util.Map<UUID, String> out = new java.util.HashMap<>();
        s.createSelectionQuery("select u.id, u.fullName from User u where u.id in :ids", Object[].class)
                .setParameter("ids", ids)
                .getResultList()
                .forEach(r -> out.put((UUID) r[0], (String) r[1]));
        return out;
    }

    public void persist(Session s, User user) {
        s.persist(user);
    }

    public void delete(Session s, User user) {
        s.remove(user);
    }
}
