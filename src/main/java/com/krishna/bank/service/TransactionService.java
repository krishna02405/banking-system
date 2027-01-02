package com.krishna.bank.service;

import com.krishna.bank.dto.AmountRequest;
import com.krishna.bank.dto.TransactionResponse;
import com.krishna.bank.entity.Account;
import com.krishna.bank.entity.Transaction;
import com.krishna.bank.exception.BadRequestException;
import com.krishna.bank.exception.ResourceNotFoundException;
import com.krishna.bank.repository.AccountRepository;
import com.krishna.bank.repository.TransactionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.regex.Pattern;

@Service
public class TransactionService {

	private static final Pattern ACCOUNT_NUMBER_PATTERN = Pattern.compile("^\\d{12}$");

	private final AccountRepository accountRepository;
	private final TransactionRepository transactionRepository;

	public TransactionService(
		AccountRepository accountRepository,
		TransactionRepository transactionRepository
	) {
		this.accountRepository = accountRepository;
		this.transactionRepository = transactionRepository;
	}

	@Transactional
	public TransactionResponse deposit(String accountNumber, AmountRequest request) {
		validateAccountNumber(accountNumber);
		BigDecimal amount = normalizeAmount(request != null ? request.amount() : null);

		Account account = accountRepository.findByAccountNumberForUpdate(accountNumber)
			.orElseThrow(() -> new ResourceNotFoundException(
				"ACCOUNT_NOT_FOUND",
				"Account not found: " + accountNumber
			));

		account.credit(amount);
		Transaction saved = transactionRepository.save(Transaction.deposit(account, amount));
		return TransactionResponse.from(saved, account.getBalance());
	}

	private void validateAccountNumber(String accountNumber) {
		if (accountNumber == null || !ACCOUNT_NUMBER_PATTERN.matcher(accountNumber).matches()) {
			throw new BadRequestException(
				"INVALID_ACCOUNT_NUMBER",
				"Account number must be exactly 12 digits"
			);
		}
	}

	private BigDecimal normalizeAmount(BigDecimal amount) {
		if (amount == null) {
			throw new BadRequestException("INVALID_AMOUNT", "Amount is required");
		}
		if (amount.scale() > 2) {
			throw new BadRequestException("INVALID_AMOUNT", "Amount must have at most 2 decimal places");
		}
		if (amount.compareTo(BigDecimal.ZERO) <= 0) {
			throw new BadRequestException("INVALID_AMOUNT", "Amount must be greater than 0");
		}
		if (amount.compareTo(Account.MAX_BALANCE) > 0) {
			throw new BadRequestException("INVALID_AMOUNT", "Amount exceeds maximum allowed value");
		}
		return amount.setScale(2);
	}
}
