package com.candidatelite.routing;

import org.apache.camel.CamelContext;
import org.apache.camel.impl.DefaultCamelContext;
import org.apache.camel.spi.Resource;
import org.apache.camel.support.PluginHelper;
import org.apache.camel.support.ResourceHelper;

import com.candidatelite.dispatcher.CentralDispatcher;

/**
 * Starts Camel without Spring: a plain DefaultCamelContext that loads camel-routes.xml
 * through Camel's XML DSL loader (camel-xml-io-dsl). The REST routes consume from the
 * camel-servlet component, whose servlet (CamelServlet) is declared in web.xml.
 */
public final class CamelBootstrap {

    public static final String ROUTES = "classpath:camel-routes.xml";

    private CamelBootstrap() {
    }

    public static CamelContext start(CentralDispatcher dispatcher) throws Exception {
        DefaultCamelContext camel = new DefaultCamelContext();
        camel.getCamelContextExtension().setName("candidatelite");
        camel.getRegistry().bind("dispatcher", dispatcher);
        Resource routes = ResourceHelper.resolveMandatoryResource(camel, ROUTES);
        PluginHelper.getRoutesLoader(camel).loadRoutes(routes);
        camel.start();
        return camel;
    }
}
