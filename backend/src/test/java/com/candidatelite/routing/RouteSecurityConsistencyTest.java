package com.candidatelite.routing;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.InputStream;
import java.util.Set;
import java.util.TreeSet;

import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * Every Camel REST route needs a security.xml rule (or the filters answer 404 before Camel), and
 * every rule needs a route (or Camel answers 404 after the security checks passed). This test
 * catches both mistakes at build time; the second one actually happened (change-password).
 */
class RouteSecurityConsistencyTest {

    private static final Set<String> VERBS = Set.of("get", "post", "put", "delete", "patch");

    @Test
    void everyRouteHasASecurityRuleAndEveryRuleHasARoute() throws Exception {
        assertEquals(securityRules(), camelRoutes());
    }

    private static Set<String> camelRoutes() throws Exception {
        Set<String> out = new TreeSet<>();
        NodeList rests = parse("camel-routes.xml").getElementsByTagName("rest");
        for (int i = 0; i < rests.getLength(); i++) {
            Element rest = (Element) rests.item(i);
            for (Node n = rest.getFirstChild(); n != null; n = n.getNextSibling()) {
                if (n instanceof Element verb && VERBS.contains(verb.getTagName())) {
                    out.add(verb.getTagName().toUpperCase() + " /api" + rest.getAttribute("path") + verb.getAttribute("path"));
                }
            }
        }
        return out;
    }

    private static Set<String> securityRules() throws Exception {
        Set<String> out = new TreeSet<>();
        NodeList rules = parse("security.xml").getElementsByTagName("endpoint");
        for (int i = 0; i < rules.getLength(); i++) {
            Element e = (Element) rules.item(i);
            out.add(e.getAttribute("method") + " " + e.getAttribute("path"));
        }
        return out;
    }

    private static Document parse(String resource) throws Exception {
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        try (InputStream in = RouteSecurityConsistencyTest.class.getClassLoader().getResourceAsStream(resource)) {
            return f.newDocumentBuilder().parse(in);
        }
    }
}
