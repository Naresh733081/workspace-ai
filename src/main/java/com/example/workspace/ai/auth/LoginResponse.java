package com.example.workspace.ai.auth;

public record LoginResponse(
        String accessToken,
        String refreshToken
) {
}