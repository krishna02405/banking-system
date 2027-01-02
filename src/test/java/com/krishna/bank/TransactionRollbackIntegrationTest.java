package com.krishna.bank;

import com.krishna.bank.dto.AccountResponse;
import com.krishna.bank.dto.AmountRequest;
import com.krishna.bank.dto.CreateAccountRequest;
import com.krishna.bank.dto.CreateCustomerRequest;
import com.krishna.bank.dto.CustomerResponse;
import com.krishna.bank.dto.TransferRequest;
import com.krishna.bank.entity.AccountType;
import com.krishna.bank.entity.Transaction;
import com.krishna.bank.entity.TransactionType;
import com.krishna.bank.repository.AccountRepository;
import com.krishna.bank.repository.TransactionRepository;
import com.krishna.bank.service.AccountService;
import com.krishna.bank.service.CustomerService;
import com.krishna.bank.service.TransactionService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

@SpringBootTest
@ActiveProfiles("test")
class TransactionRollbackIntegrationTest {

	@Autowired
	private CustomerService customerService;

	@Autowired
	private AccountService accountService;

	@Autowired
	private TransactionService transactionService;

	@Autowired
	private AccountRepository accountRepository;

	@MockitoSpyBean
	private TransactionRepository transactionRepository;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private TransactionTemplate transactionTemplate;

	private final List<Long> createdAccountIds = new ArrayList<>();
	private final List<Long> createdCustomerIds = new ArrayList<>();

	@AfterEach
	void cleanUp() {
		Mockito.reset(transactionRepository);
		transactionTemplate.executeWithoutResult(status -> {
			if (!createdAccountIds.isEmpty()) {
				entityManager.createQuery(
					"DELETE FROM Transaction t WHERE t.fromAccount.id IN :ids OR t.toAccount.id IN :ids"
				).setParameter("ids", createdAccountIds).executeUpdate();
				entityManager.createQuery("DELETE FROM Account a WHERE a.id IN :ids")
					.setParameter("ids", createdAccountIds).executeUpdate();
			}
			if (!createdCustomerIds.isEmpty()) {
				entityManager.createQuery("DELETE FROM Customer c WHERE c.id IN :ids")
					.setParameter("ids", createdCustomerIds).executeUpdate();
			}
		});
		createdAccountIds.clear();
		createdCustomerIds.clear();
	}

	@Test
	void transferRollsBackBothBalancesWhenSavingTransactionFails() {
		AccountResponse from = createAccount("500.00");
		AccountResponse to = createAccount("0.00");
		stubSaveFailureAfterFlush();

		assertThatThrownBy(() -> transactionService.transfer(
			new TransferRequest(from.accountNumber(), to.accountNumber(), new BigDecimal("200.00"))
		))
			.isInstanceOf(DataAccessResourceFailureException.class)
			.hasMessage("Simulated transaction save failure");

		assertThat(accountRepository.findById(from.id()).orElseThrow().getBalance())
			.isEqualByComparingTo(new BigDecimal("500.00"));
		assertThat(accountRepository.findById(to.id()).orElseThrow().getBalance())
			.isEqualByComparingTo(new BigDecimal("0.00"));
		assertThat(countTransactionsOfType(List.of(from.id(), to.id()), TransactionType.TRANSFER)).isZero();
	}

	@Test
	void depositRollsBackBalanceWhenSavingTransactionFails() {
		AccountResponse account = createAccount("100.00");
		stubSaveFailureAfterFlush();

		assertThatThrownBy(() -> transactionService.deposit(
			account.accountNumber(),
			new AmountRequest(new BigDecimal("250.00"))
		))
			.isInstanceOf(DataAccessResourceFailureException.class)
			.hasMessage("Simulated transaction save failure");

		assertThat(accountRepository.findById(account.id()).orElseThrow().getBalance())
			.isEqualByComparingTo(new BigDecimal("100.00"));
		assertThat(countTransactionsOfType(List.of(account.id()), TransactionType.DEPOSIT)).isEqualTo(1);
	}

	@Test
	void withdrawRollsBackBalanceWhenSavingTransactionFails() {
		AccountResponse account = createAccount("300.00");
		stubSaveFailureAfterFlush();

		assertThatThrownBy(() -> transactionService.withdraw(
			account.accountNumber(),
			new AmountRequest(new BigDecimal("100.00"))
		))
			.isInstanceOf(DataAccessResourceFailureException.class)
			.hasMessage("Simulated transaction save failure");

		assertThat(accountRepository.findById(account.id()).orElseThrow().getBalance())
			.isEqualByComparingTo(new BigDecimal("300.00"));
		assertThat(countTransactionsOfType(List.of(account.id()), TransactionType.WITHDRAWAL)).isZero();
	}

	private void stubSaveFailureAfterFlush() {
		doAnswer(invocation -> {
			accountRepository.flush();
			throw new DataAccessResourceFailureException("Simulated transaction save failure");
		}).when(transactionRepository).save(any(Transaction.class));
	}

	private AccountResponse createAccount(String initialDeposit) {
		String email = "rollback." + UUID.randomUUID() + "@example.com";
		CustomerResponse customer = customerService.createCustomer(
			new CreateCustomerRequest("Rollback User", email, "9876543210")
		);
		createdCustomerIds.add(customer.id());

		AccountResponse account = accountService.openAccount(new CreateAccountRequest(customer.id(), AccountType.SAVINGS));
		createdAccountIds.add(account.id());

		if (new BigDecimal(initialDeposit).compareTo(BigDecimal.ZERO) > 0) {
			transactionService.deposit(account.accountNumber(), new AmountRequest(new BigDecimal(initialDeposit)));
		}
		return account;
	}

	private long countTransactionsOfType(List<Long> accountIds, TransactionType type) {
		return transactionRepository.findAll().stream()
			.filter(tx -> tx.getType() == type)
			.filter(tx -> (tx.getFromAccount() != null && accountIds.contains(tx.getFromAccount().getId()))
				|| (tx.getToAccount() != null && accountIds.contains(tx.getToAccount().getId())))
			.count();
	}
}
