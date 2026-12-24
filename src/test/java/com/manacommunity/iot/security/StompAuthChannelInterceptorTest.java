package com.manacommunity.iot.security;

import com.manacommunity.common.model.Community;
import com.manacommunity.common.security.JwtTokenProvider;
import com.manacommunity.common.user.model.AppUser;
import com.manacommunity.common.user.repository.AppUserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;

import java.security.Principal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class StompAuthChannelInterceptorTest {

    private final JwtTokenProvider tokens = mock(JwtTokenProvider.class);
    private final AppUserRepository users = mock(AppUserRepository.class);
    private final StompAuthChannelInterceptor interceptor = new StompAuthChannelInterceptor(tokens, users);

    @ParameterizedTest
    @CsvSource({
            "MEMBER,      /topic/community/1/iot-feed, true",
            "MEMBER,      /topic/emergency/1,          true",
            "MEMBER,      /topic/community/1/metering, false",
            "ADMIN,       /topic/community/1/metering, true",
            "ADMIN,       /topic/community/2/metering, false",
            "ADMIN,       /topic/emergency/2,          false",
            "ADMIN,       /topic/community/*/iot-feed, false",
            "ADMIN,       /topic/**,                   false",
            "SUPER_ADMIN, /topic/community/2/metering, true"
    })
    void subscriptionsAreScopedToCommunityAndRole(String role, String destination, boolean allowed) {
        Message<byte[]> message = frame(StompCommand.SUBSCRIBE, destination, null, connect(role, true));
        if (allowed) {
            assertThatCode(() -> interceptor.preSend(message, null)).doesNotThrowAnyException();
        } else {
            assertRejected(message);
        }
    }

    @Test
    void anonymousAndInactiveUsersCannotConnectOrSubscribe() {
        assertRejected(frame(StompCommand.CONNECT, null, null, null));
        assertRejected(frame(StompCommand.CONNECT, null, "Bearer forged", null));
        assertRejected(frame(StompCommand.SUBSCRIBE, "/topic/emergency/1", null, null));
        assertThatThrownBy(() -> connect("ADMIN", false)).isInstanceOf(MessageDeliveryException.class);
    }

    @Test
    void clientsCannotPublishEvenAsSuperAdmin() {
        assertRejected(frame(StompCommand.SEND, "/topic/emergency/1", null, connect("SUPER_ADMIN", true)));
    }

    private Principal connect(String role, boolean active) {
        when(tokens.validateToken("good")).thenReturn(true);
        when(tokens.isAccessToken("good")).thenReturn(true);
        when(tokens.getUserId("good")).thenReturn(7L);
        when(users.findById(7L)).thenReturn(Optional.of(AppUser.builder().id(7L).email("u@iot.test").role(role)
                .isActive(active).community(Community.builder().id(1L).build()).build()));
        Message<?> connected = interceptor.preSend(frame(StompCommand.CONNECT, null, "Bearer good", null), null);
        return StompHeaderAccessor.getAccessor(connected, StompHeaderAccessor.class).getUser();
    }

    private void assertRejected(Message<byte[]> message) {
        assertThatThrownBy(() -> interceptor.preSend(message, null)).isInstanceOf(MessageDeliveryException.class);
    }

    private static Message<byte[]> frame(StompCommand command, String destination, String auth, Principal user) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(command);
        accessor.setLeaveMutable(true);
        if (destination != null) accessor.setDestination(destination);
        if (auth != null) accessor.setNativeHeader("Authorization", auth);
        if (user != null) accessor.setUser(user);
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }
}
