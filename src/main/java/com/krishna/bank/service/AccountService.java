package com.krishna.bank.service;

import com.krishna.bank.dto.AccountResponse;
import com.krishna.bank.dto.CreateAccountRequest;
import com.krishna.bank.entity.Account;
import com.krishna.bank.entity.Customer;
import com.krishna.bank.exception.BadRequestException;
import com.krishna.bank.exception.ConflictException;
import com.krishna.bank.exception.ResourceNotFoundException;
import com.krishna.bank.repository.AccountRepository;
import com.krishna.bank.repository.CustomerRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.regex.Pattern;

@Service
public class AccountService {

	private static final Pattern ACCOUNT_NUMBER_PATTERN = Pattern.compile("^\\d{12}$");
	private static final int MAX_GENERATION_ATTEMPTS = 10;

	private final AccountRepository accountRepository;
	private final CustomerRepository customerRepository;
	private final AccountNumberGenerator accountNumberGenerator;

	public AccountService(
		AccountRepository accountRepository,
		CustomerRepository customerRepository,
		AccountNumberGenerator accountNumberGenerator
	) {
		this.accountRepository = accountRepository;
		this.customerRepository = customerRepository;
		this.accountNumberGenerator = accountNumberGenerator;
	}

	@Transactional
	public AccountResponse openAccount(CreateAccountRequest request) {
		Customer customer = customerRepository.findById(request.customerId())
			.orElseThrow(() -> new ResourceNotFoundException(
				"CUSTOMER_NOT_FOUND",
				"Customer not found: " + request.customerId()
			));

		String accountNumber = generateUniqueAccountNumber();
		Account saved = accountRepository.save(new Account(accountNumber, request.type(), customer));
		return AccountResponse.from(saved);
	}

	@Transactional(readOnly = true)
	public AccountResponse getAccountByNumber(String accountNumber) {
		if (accountNumber == null || !ACCOUNT_NUMBER_PATTERN.matcher(accountNumber).matches()) {
			throw new BadRequestException(
				"INVALID_ACCOUNT_NUMBER",
				"Account number must be exactly 12 digits"
			);
		}

		Account account = accountRepository.findByAccountNumber(accountNumber)
			.orElseThrow(() -> new ResourceNotFoundException(
				"ACCOUNT_NOT_FOUND",
				"Account not found: " + accountNumber
			));
		return AccountResponse.from(account);
	}

	private String generateUniqueAccountNumber() {
		for (int attempt = 0; attempt < MAX_GENERATION_ATTEMPTS; attempt++) {
			String candidate = accountNumberGenerator.generate();
			if (!accountRepository.existsByAccountNumber(candidate)) {
				return candidate;
			}
		}
		throw new ConflictException(
			"ACCOUNT_NUMBER_GENERATION_FAILED",
			"Could not generate a unique account number, please try again"
		);
	}
}
