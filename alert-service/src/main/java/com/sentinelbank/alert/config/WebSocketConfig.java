package com.sentinelbank.alert.config;

import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.HandshakeInterceptor;

import com.sentinelbank.alert.channel.LiveChannel;
import com.sentinelbank.common.messaging.ActivitySender;
import com.sentinelbank.common.web.CurrentUser;
import com.sentinelbank.common.web.NotRecordedException;

@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private static final Logger log = LoggerFactory.getLogger(WebSocketConfig.class);

    private final LiveChannel live;
    private final ActivitySender activity;
    private final AlertProperties properties;

    public WebSocketConfig(LiveChannel live, ActivitySender activity, AlertProperties properties) {
        this.live = live;
        this.activity = activity;
        this.properties = properties;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(live, "/api/alerts/live")
                .addInterceptors(new RecordViewer())
                .setAllowedOrigins(properties.live().allowedOrigins().toArray(String[]::new));
    }

    /** The watchers are watched: without an audit record, no live alerts. */
    private final class RecordViewer implements HandshakeInterceptor {

        @Override
        public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler handler,
                                       Map<String, Object> attributes) {
            try {
                activity.success(CurrentUser.employee().username(), "LIVE_ALERTS_OPENED", "alerts", "live", Map.of());
                return true;
            } catch (NotRecordedException e) {
                log.error("Live alerts refused", e);
                response.setStatusCode(HttpStatus.SERVICE_UNAVAILABLE);
                return false;
            }
        }

        @Override
        public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler handler,
                                   Exception exception) {
            // nothing to do
        }
    }
}
