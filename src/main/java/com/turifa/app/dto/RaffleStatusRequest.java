package com.turifa.app.dto;

import com.turifa.app.enums.RaffleStatus;

import jakarta.validation.constraints.NotNull;

public record RaffleStatusRequest(@NotNull RaffleStatus status) {
}
