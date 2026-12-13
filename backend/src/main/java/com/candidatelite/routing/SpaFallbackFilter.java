package com.candidatelite.routing;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * The Ember app uses browser history URLs (/login, /signup, ...). When such a URL is loaded
 * directly, forward it to index.html so the client router can handle it. API paths and
 * real files (anything with an extension) are never touched.
 */
public class SpaFallbackFilter extends HttpFilter {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doFilter(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        boolean clientRoute = ("GET".equals(request.getMethod()) || "HEAD".equals(request.getMethod()))
                && !path.equals("/") && !path.startsWith("/api/") && !path.equals("/api")
                && !path.substring(path.lastIndexOf('/') + 1).contains(".");
        if (clientRoute && getServletContext().getResource("/index.html") != null) {
            request.getRequestDispatcher("/index.html").forward(request, response);
            return;
        }
        chain.doFilter(request, response);
    }
}
