package com.krishna.bank.dto;

import com.krishna.bank.entity.Account;
import com.krishna.bank.entity.AccountStatus;
import com.krishna.bank.entity.AccountType;

import java.math.BigDecimal;
import java.time.Instant;

public record AccountResponse(
	Long id,
	String accountNumber,
	AccountType type,
	BigDecimal balance,
	AccountStatus status,
	Long customerId,
	Instant createdAt
) {
	public static AccountResponse from(Account account) {
		return new AccountResponse(
			account.getId(),
			account.getAccountNumber(),
			account.getType(),
			account.getBalance(),
			account.getStatus(),
			account.getCustomer().getId(),
			account.getCreatedAt()
		);
	}
}
