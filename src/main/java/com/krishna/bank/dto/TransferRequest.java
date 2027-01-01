package com.krishna.bank.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.math.BigDecimal;

public record TransferRequest(
	@NotBlank(message = "fromAccount is required")
	@Pattern(regexp = "^\\d{12}$", message = "fromAccount must be exactly 12 digits")
	String fromAccount,

	@NotBlank(message = "toAccount is required")
	@Pattern(regexp = "^\\d{12}$", message = "toAccount must be exactly 12 digits")
	String toAccount,

	@NotNull(message = "amount is required")
	@DecimalMin(value = "0.01", message = "amount must be greater than 0")
	@Digits(integer = 17, fraction = 2, message = "amount must have at most 17 integer digits and 2 decimal places")
	BigDecimal amount
) {
}
