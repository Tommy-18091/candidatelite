package com.candidatelite.factory;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import com.candidatelite.exception.ApiException;

/**
 * Factory/registry that resolves the controller action for an API operation key
 * (the Camel REST route id, e.g. {@code auth.login}). Controllers register their
 * actions at startup; the map is read-only afterwards.
 */
public final class ControllerFactory {

    private final Map<String, ControllerAction> actions;

    private ControllerFactory(Map<String, ControllerAction> actions) {
        this.actions = Collections.unmodifiableMap(actions);
    }

    public static Builder builder() {
        return new Builder();
    }

    public ControllerAction resolve(String operation) {
        ControllerAction action = operation == null ? null : actions.get(operation);
        if (action == null) {
            throw ApiException.notFound("Unknown operation");
        }
        return action;
    }

    public Set<String> operations() {
        return actions.keySet();
    }

    /** Lets each controller register its own operations. */
    public interface Registrar {
        void registerTo(Builder builder);
    }

    public static final class Builder {
        private final Map<String, ControllerAction> actions = new HashMap<>();

        public Builder register(String operation, ControllerAction action) {
            if (actions.putIfAbsent(operation, action) != null) {
                throw new IllegalStateException("Duplicate operation: " + operation);
            }
            return this;
        }

        public Builder register(Registrar registrar) {
            registrar.registerTo(this);
            return this;
        }

        public ControllerFactory build() {
            return new ControllerFactory(new HashMap<>(actions));
        }
    }
}
