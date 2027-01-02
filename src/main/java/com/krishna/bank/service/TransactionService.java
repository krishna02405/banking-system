package com.krishna.bank.service;

import com.krishna.bank.dto.AmountRequest;
import com.krishna.bank.dto.TransactionResponse;
import com.krishna.bank.dto.TransferRequest;
import com.krishna.bank.entity.Account;
import com.krishna.bank.entity.AccountStatus;
import com.krishna.bank.entity.Transaction;
import com.krishna.bank.exception.BadRequestException;
import com.krishna.bank.exception.ConflictException;
import com.krishna.bank.exception.ResourceNotFoundException;
import com.krishna.bank.repository.AccountIdView;
import com.krishna.bank.repository.AccountRepository;
import com.krishna.bank.repository.TransactionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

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

	@Transactional
	public TransactionResponse withdraw(String accountNumber, AmountRequest request) {
		validateAccountNumber(accountNumber);
		BigDecimal amount = normalizeAmount(request != null ? request.amount() : null);

		Account account = accountRepository.findByAccountNumberForUpdate(accountNumber)
			.orElseThrow(() -> new ResourceNotFoundException(
				"ACCOUNT_NOT_FOUND",
				"Account not found: " + accountNumber
			));

		account.debit(amount);
		Transaction saved = transactionRepository.save(Transaction.withdrawal(account, amount));
		return TransactionResponse.from(saved, account.getBalance());
	}

	@Transactional
	public TransactionResponse transfer(TransferRequest request) {
		if (request == null) {
			throw new BadRequestException("INVALID_REQUEST", "Transfer request is required");
		}
		String fromNumber = request.fromAccount();
		String toNumber = request.toAccount();
		validateAccountNumber(fromNumber);
		validateAccountNumber(toNumber);
		BigDecimal amount = normalizeAmount(request.amount());

		if (fromNumber.equals(toNumber)) {
			throw new BadRequestException(
				"SAME_ACCOUNT_TRANSFER",
				"Source and destination accounts must differ"
			);
		}

		// Load only scalar IDs first so unlocked Account entities are never cached before FOR UPDATE.
		List<AccountIdView> idViews = accountRepository.findIdsByAccountNumberIn(List.of(fromNumber, toNumber));
		Map<String, Long> idsByNumber = idViews.stream()
			.collect(Collectors.toMap(AccountIdView::accountNumber, AccountIdView::id));

		Long fromId = idsByNumber.get(fromNumber);
		if (fromId == null) {
			throw new ResourceNotFoundException("ACCOUNT_NOT_FOUND", "Source account not found: " + fromNumber);
		}
		Long toId = idsByNumber.get(toNumber);
		if (toId == null) {
			throw new ResourceNotFoundException("ACCOUNT_NOT_FOUND", "Destination account not found: " + toNumber);
		}

		// Always acquire locks in ascending primary-key order to prevent deadlocks.
		Long firstId = Math.min(fromId, toId);
		Long secondId = Math.max(fromId, toId);
		Account firstLocked = accountRepository.findByIdForUpdate(firstId)
			.orElseThrow(() -> new ResourceNotFoundException("ACCOUNT_NOT_FOUND", "Account not found"));
		Account secondLocked = accountRepository.findByIdForUpdate(secondId)
			.orElseThrow(() -> new ResourceNotFoundException("ACCOUNT_NOT_FOUND", "Account not found"));

		Account fromAccount = fromId.equals(firstId) ? firstLocked : secondLocked;
		Account toAccount = toId.equals(firstId) ? firstLocked : secondLocked;

		// Check both accounts before mutating either so failed transfers leave state untouched.
		ensureActive(fromAccount);
		ensureActive(toAccount);

		fromAccount.debit(amount);
		toAccount.credit(amount);
		Transaction saved = transactionRepository.save(Transaction.transfer(fromAccount, toAccount, amount));
		return TransactionResponse.from(saved);
	}

	private void ensureActive(Account account) {
		if (account.getStatus() != AccountStatus.ACTIVE) {
			throw new ConflictException(
				"ACCOUNT_NOT_ACTIVE",
				"Account is " + account.getStatus() + " and cannot send or receive money"
			);
		}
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
