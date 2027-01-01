package com.krishna.bank.dto;

import com.krishna.bank.entity.Account;
import com.krishna.bank.entity.Transaction;
import com.krishna.bank.entity.TransactionType;

import java.math.BigDecimal;
import java.time.Instant;

public record TransactionResponse(
	Long id,
	TransactionType type,
	BigDecimal amount,
	String fromAccountNumber,
	String toAccountNumber,
	BigDecimal balanceAfter,
	Instant createdAt
) {
	public static TransactionResponse from(Transaction transaction, BigDecimal balanceAfter) {
		Account fromAccount = transaction.getFromAccount();
		Account toAccount = transaction.getToAccount();
		return new TransactionResponse(
			transaction.getId(),
			transaction.getType(),
			transaction.getAmount(),
			fromAccount != null ? fromAccount.getAccountNumber() : null,
			toAccount != null ? toAccount.getAccountNumber() : null,
			balanceAfter,
			transaction.getCreatedAt()
		);
	}

	public static TransactionResponse from(Transaction transaction) {
		return from(transaction, null);
	}
}
