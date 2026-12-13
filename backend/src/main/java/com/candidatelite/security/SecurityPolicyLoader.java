package com.candidatelite.security;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import com.candidatelite.entity.Role;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Parses security.xml into a {@link SecurityPolicyRegistry}. The parser is hardened against
 * XXE (no DTDs, no external entities). Any invalid rule stops startup: a broken security
 * policy must never be half-applied.
 */
public final class SecurityPolicyLoader {

    private static final Logger LOG = LoggerFactory.getLogger(SecurityPolicyLoader.class);

    private static final Set<String> METHODS = Set.of("GET", "POST", "PUT", "PATCH", "DELETE");

    private SecurityPolicyLoader() {
    }

    public static SecurityPolicyRegistry loadFromClasspath(String resource) {
        try (InputStream in = SecurityPolicyLoader.class.getClassLoader().getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("Security policy not found: " + resource);
            }
            return load(in);
        } catch (IllegalStateException e) {
            LOG.error("Security policy {} is invalid: {}", resource, e.getMessage());
            throw e;
        } catch (Exception e) {
            LOG.error("Cannot load security policy {}", resource, e);
            throw new IllegalStateException("Cannot load security policy " + resource + ": " + e.getMessage(), e);
        }
    }

    public static SecurityPolicyRegistry load(InputStream in) throws Exception {
        Document doc = secureBuilder().parse(in);
        Element root = doc.getDocumentElement();
        if (!"security".equals(root.getTagName())) {
            throw new IllegalArgumentException("Root element must be <security>");
        }
        List<EndpointRule> rules = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        NodeList endpoints = root.getElementsByTagName("endpoint");
        for (int i = 0; i < endpoints.getLength(); i++) {
            EndpointRule rule = parseEndpoint((Element) endpoints.item(i));
            String key = rule.method() + " " + rule.path().source();
            if (!seen.add(key)) {
                throw new IllegalArgumentException("Duplicate endpoint rule: " + key);
            }
            rules.add(rule);
        }
        return new SecurityPolicyRegistry(rules);
    }

    private static EndpointRule parseEndpoint(Element e) {
        String path = required(e, "path");
        String method = required(e, "method").toUpperCase(Locale.ROOT);
        if (!METHODS.contains(method)) {
            throw new IllegalArgumentException("Unsupported method '" + method + "' for " + path);
        }
        AccessLevel access = AccessLevel.valueOf(required(e, "access").toUpperCase(Locale.ROOT));
        Set<Role> roles = EnumSet.noneOf(Role.class);
        String rolesAttr = e.getAttribute("roles");
        if (!rolesAttr.isBlank()) {
            for (String r : rolesAttr.split(",")) {
                roles.add(Role.valueOf(r.trim().toUpperCase(Locale.ROOT)));
            }
        }
        return new EndpointRule(new PathPattern(path), method, access, roles);
    }

    private static String required(Element e, String attribute) {
        String value = e.getAttribute(attribute);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("<" + e.getTagName() + "> is missing '" + attribute + "'");
        }
        return value.trim();
    }

    private static DocumentBuilder secureBuilder() throws Exception {
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        f.setFeature("http://xml.org/sax/features/external-general-entities", false);
        f.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        f.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        f.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        f.setXIncludeAware(false);
        f.setExpandEntityReferences(false);
        f.setNamespaceAware(false);
        return f.newDocumentBuilder();
    }
}
