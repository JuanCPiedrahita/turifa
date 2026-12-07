package com.turifa.app.dto;

import java.util.List;

public record UserSessionResponse(Long userId, String fullName, String email, List<String> roles) {
}
