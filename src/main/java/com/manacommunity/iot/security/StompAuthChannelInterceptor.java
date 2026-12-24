package com.manacommunity.iot.security;

import com.manacommunity.common.security.JwtTokenProvider;
import com.manacommunity.common.user.model.AppUser;
import com.manacommunity.common.user.repository.AppUserRepository;
import com.manacommunity.common.user.security.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Authenticates STOMP sessions and scopes subscriptions to the caller's community.
 *
 * <p>The HTTP upgrade on {@code /ws} is public, so this is the only access control on live
 * telemetry. Client SEND frames are always rejected: this service has no message handlers, and
 * the simple broker would otherwise relay a forged {@code /topic/emergency/*} message.
 */
@Component
@RequiredArgsConstructor
public class StompAuthChannelInterceptor implements ChannelInterceptor {

    // Digits only: the simple broker expands wildcards such as /topic/community/*/iot-feed.
    private static final Pattern COMMUNITY_TOPIC =
            Pattern.compile("^/topic/(?:community/(\\d{1,18})/(iot-feed|metering)|emergency/(\\d{1,18}))$");

    private final JwtTokenProvider jwtTokenProvider;
    private final AppUserRepository userRepository;

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null || accessor.getCommand() == null) {
            return message; // heartbeat
        }
        StompCommand command = accessor.getCommand();
        if (command == StompCommand.CONNECT || command == StompCommand.STOMP) {
            accessor.setUser(authenticate(message, accessor));
        } else if (command == StompCommand.SUBSCRIBE) {
            authorizeSubscription(message, accessor);
        } else if (command == StompCommand.SEND) {
            throw new MessageDeliveryException(message, "Publishing is not allowed");
        }
        return message;
    }

    private Authentication authenticate(Message<?> message, StompHeaderAccessor accessor) {
        String header = accessor.getFirstNativeHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            throw new MessageDeliveryException(message, "Authentication required");
        }
        String token = header.substring(7).trim();
        if (!jwtTokenProvider.validateToken(token) || !jwtTokenProvider.isAccessToken(token)) {
            throw new MessageDeliveryException(message, "Invalid or expired token");
        }
        Long userId = jwtTokenProvider.getUserId(token);
        AppUser user = userId == null ? null : userRepository.findById(userId).orElse(null);
        if (user == null || Boolean.FALSE.equals(user.getIsActive()) || user.getRole() == null) {
            throw new MessageDeliveryException(message, "Authentication required");
        }
        UserPrincipal principal = new UserPrincipal(user.getId(), user.getEmail(), null,
                List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().toUpperCase(Locale.ROOT))), user);
        return new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
    }

    private void authorizeSubscription(Message<?> message, StompHeaderAccessor accessor) {
        if (!(accessor.getUser() instanceof Authentication auth)
                || !(auth.getPrincipal() instanceof UserPrincipal principal)) {
            throw new MessageDeliveryException(message, "Authentication required");
        }
        String destination = accessor.getDestination();
        Matcher matcher = COMMUNITY_TOPIC.matcher(destination == null ? "" : destination);
        if (!matcher.matches()) {
            throw new MessageDeliveryException(message, "Unknown topic");
        }
        Long communityId = Long.valueOf(matcher.group(1) != null ? matcher.group(1) : matcher.group(3));
        if (!IotAccessGuard.isSuperAdmin(principal) && !communityId.equals(principal.getCommunityId())) {
            throw new MessageDeliveryException(message, "Topic belongs to another community");
        }
        // The metering feed carries every unit's consumption, so residents may not watch it.
        if ("metering".equals(matcher.group(2)) && !IotAccessGuard.isManager(principal)) {
            throw new MessageDeliveryException(message, "Facility manager or admin role required");
        }
    }
}
