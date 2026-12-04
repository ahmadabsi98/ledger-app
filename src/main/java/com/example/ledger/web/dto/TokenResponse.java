package com.example.ledger.web.dto;

public record TokenResponse(String accessToken, String tokenType, long expiresIn) {
}
