package com.candidatelite.dispatcher;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import org.apache.camel.Exchange;
import org.apache.camel.Message;
import org.apache.camel.Processor;
import org.apache.camel.http.common.HttpMessage;

import com.candidatelite.config.Json;
import com.candidatelite.exception.ExceptionMapper;
import com.candidatelite.factory.ControllerAction;
import com.candidatelite.factory.ControllerFactory;

import jakarta.servlet.http.HttpServletRequest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The single Camel processor behind every REST route.
 *
 * <p>The REST route's id is the operation key (see camel-routes.xml). The dispatcher asks the
 * {@link ControllerFactory} for the matching handler, invokes it, and writes the
 * {@link ApiResponse} back to the exchange. All exceptions are converted here, so no stack
 * trace ever reaches the client.
 *
 * <p>camel-servlet runs synchronously on the servlet container thread and direct: routes do not
 * switch threads, so the ThreadLocal tenant/request context set by the filters is visible here.
 */
public class CentralDispatcher implements Processor {

    private static final Logger LOG = LoggerFactory.getLogger(CentralDispatcher.class);

    private final ControllerFactory controllerFactory;

    public CentralDispatcher(ControllerFactory controllerFactory) {
        this.controllerFactory = controllerFactory;
    }

    @Override
    public void process(Exchange exchange) throws Exception {
        Message in = exchange.getIn();
        String operation = exchange.getFromRouteId();
        HttpServletRequest servletRequest = in instanceof HttpMessage http ? http.getRequest() : null;

        Map<String, String> pathParams = new HashMap<>();
        in.getHeaders().forEach((name, value) -> {
            if (value instanceof String s && !name.startsWith("Camel")) {
                pathParams.put(name, s);
            }
        });

        ApiResponse response;
        LOG.debug("Operation {} started", operation);
        try {
            ControllerAction action = controllerFactory.resolve(operation);
            String body = in.getBody(String.class);
            response = action.handle(new ApiRequest(servletRequest, pathParams, body));
        } catch (Throwable t) {
            LOG.debug("Operation {} threw {}", operation, t.getClass().getSimpleName());
            response = ExceptionMapper.toResponse(t);
        }
        LOG.info("Operation {} -> {}", operation, response.status());
        write(exchange, response);
    }

    private static void write(Exchange exchange, ApiResponse response) throws Exception {
        Message out = exchange.getMessage();
        // camel-servlet copies message headers to the HTTP response; drop the request's
        // headers (cookies, CSRF token, ...) so they are never echoed back.
        out.getHeaders().clear();
        out.setHeader(Exchange.HTTP_RESPONSE_CODE, response.status());
        out.setHeader("Cache-Control", "no-store");
        exchange.setProperty(Exchange.CHARSET_NAME, StandardCharsets.UTF_8.name());
        if (response.body() == null) {
            out.setBody(null);
        } else {
            out.setHeader(Exchange.CONTENT_TYPE, "application/json; charset=UTF-8");
            out.setBody(Json.MAPPER.writeValueAsString(response.body()));
        }
    }
}
