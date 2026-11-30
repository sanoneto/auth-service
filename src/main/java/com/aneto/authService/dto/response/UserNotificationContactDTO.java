package com.aneto.authService.dto.response;

public record UserNotificationContactDTO(
        String username,
        String email,
        String telegramChatId,
        String role
) {}