package com.candidatelite.security;

import java.util.List;
import java.util.Optional;

/**
 * In-memory security policy built from security.xml at startup (read-only afterwards).
 * Deny by default: a path with no rule is reported as not found.
 */
public final class SecurityPolicyRegistry {

    /** Result of looking up a request. */
    public sealed interface Match {
        record Found(EndpointRule rule) implements Match { }
        record MethodNotAllowed() implements Match { }
        record NotFound() implements Match { }
    }

    private final List<EndpointRule> rules;

    public SecurityPolicyRegistry(List<EndpointRule> rules) {
        this.rules = List.copyOf(rules);
    }

    public Match match(String method, String path) {
        boolean pathKnown = false;
        for (EndpointRule rule : rules) {
            if (rule.path().matches(path)) {
                pathKnown = true;
                if (rule.method().equalsIgnoreCase(method)) {
                    return new Match.Found(rule);
                }
            }
        }
        return pathKnown ? new Match.MethodNotAllowed() : new Match.NotFound();
    }

    public Optional<EndpointRule> find(String method, String path) {
        return match(method, path) instanceof Match.Found f ? Optional.of(f.rule()) : Optional.empty();
    }

    public List<EndpointRule> rules() {
        return rules;
    }
}
