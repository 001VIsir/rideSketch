package org.ridesketch.dto;

public record AuthPayload(String token, Long userId, String username, String nickname) {
}
