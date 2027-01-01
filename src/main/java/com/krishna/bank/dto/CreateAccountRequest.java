package com.krishna.bank.dto;

import com.krishna.bank.entity.AccountType;
import jakarta.validation.constraints.NotNull;

public record CreateAccountRequest(
	@NotNull(message = "customerId is required")
	Long customerId,

	@NotNull(message = "type is required")
	AccountType type
) {
}
