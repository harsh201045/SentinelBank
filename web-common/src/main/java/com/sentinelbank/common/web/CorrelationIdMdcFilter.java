package com.sentinelbank.common.web;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Picks up the X-Correlation-Id the gateway added, and puts it in the logging
 * context (MDC). Now every log line and every activity event of this request
 * carries the same ID as the gateway's log line.
 *
 * Also picks up the employee's IP address, which the gateway puts in X-Client-Ip
 * (this service itself only sees the gateway's address).
 *
 * The header is validated again here (zero trust): someone calling this service
 * directly, bypassing the gateway, can't inject junk into our logs either.
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdMdcFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Correlation-Id";
    public static final String MDC_KEY = "correlationId";
    public static final String CLIENT_IP_HEADER = "X-Client-Ip";
    public static final String CLIENT_IP_MDC_KEY = "clientIp";

    private static final Pattern SAFE_ID = Pattern.compile("^[A-Za-z0-9-]{8,64}$");
    private static final Pattern IP_ADDRESS = Pattern.compile("^[0-9A-Fa-f.:]{2,45}$");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String incoming = request.getHeader(HEADER);
        String correlationId = incoming != null && SAFE_ID.matcher(incoming).matches()
                ? incoming
                : UUID.randomUUID().toString();
        MDC.put(MDC_KEY, correlationId);
        String clientIp = request.getHeader(CLIENT_IP_HEADER);
        MDC.put(CLIENT_IP_MDC_KEY, clientIp != null && IP_ADDRESS.matcher(clientIp).matches()
                ? clientIp
                : request.getRemoteAddr());
        response.setHeader(HEADER, correlationId);
        try {
            chain.doFilter(request, response);
        } finally {
            // Threads are reused: never let one request's ID leak into the next request's logs
            MDC.clear();
        }
    }
}
