package com.candidatelite.security;

import java.util.regex.Pattern;

/** URL pattern such as {@code /api/candidates/{id}}; each {name} matches exactly one segment. */
public final class PathPattern {

    private static final Pattern VALID = Pattern.compile("^(/[A-Za-z0-9._-]+|/\\{[A-Za-z][A-Za-z0-9]*})+$");

    private final String source;
    private final Pattern regex;

    public PathPattern(String source) {
        if (source == null || !VALID.matcher(source).matches()) {
            throw new IllegalArgumentException("Invalid path pattern: " + source);
        }
        this.source = source;
        StringBuilder sb = new StringBuilder("^");
        for (String segment : source.substring(1).split("/")) {
            sb.append('/');
            sb.append(segment.startsWith("{") ? "[^/]+" : Pattern.quote(segment));
        }
        this.regex = Pattern.compile(sb.append('$').toString());
    }

    public boolean matches(String path) {
        return path != null && regex.matcher(path).matches();
    }

    public String source() {
        return source;
    }
}
