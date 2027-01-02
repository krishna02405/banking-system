package com.krishna.bank;

import com.krishna.bank.dto.AccountResponse;
import com.krishna.bank.dto.AmountRequest;
import com.krishna.bank.dto.CreateAccountRequest;
import com.krishna.bank.dto.CreateCustomerRequest;
import com.krishna.bank.dto.CustomerResponse;
import com.krishna.bank.dto.TransferRequest;
import com.krishna.bank.entity.Account;
import com.krishna.bank.entity.AccountType;
import com.krishna.bank.entity.Transaction;
import com.krishna.bank.entity.TransactionType;
import com.krishna.bank.exception.ConflictException;
import com.krishna.bank.repository.AccountRepository;
import com.krishna.bank.repository.TransactionRepository;
import com.krishna.bank.service.AccountService;
import com.krishna.bank.service.CustomerService;
import com.krishna.bank.service.TransactionService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class MoneyConcurrencyIntegrationTest {

	@Autowired
	private CustomerService customerService;

	@Autowired
	private AccountService accountService;

	@Autowired
	private TransactionService transactionService;

	@Autowired
	private AccountRepository accountRepository;

	@Autowired
	private TransactionRepository transactionRepository;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private TransactionTemplate transactionTemplate;

	private final List<Long> createdAccountIds = new ArrayList<>();
	private final List<Long> createdCustomerIds = new ArrayList<>();

	@AfterEach
	void cleanUp() {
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
	void tenParallelWithdrawalsOf200From1000AllowExactlyFive() throws Exception {
		AccountResponse account = createAccountWithBalance("1000.00");
		int threads = 10;
		CountDownLatch ready = new CountDownLatch(threads);
		CountDownLatch start = new CountDownLatch(1);
		AtomicInteger succeeded = new AtomicInteger();
		AtomicInteger insufficient = new AtomicInteger();
		List<Throwable> unexpected = new ArrayList<>();

		try (ExecutorService executor = Executors.newFixedThreadPool(threads)) {
			List<Future<?>> futures = new ArrayList<>();
			for (int i = 0; i < threads; i++) {
				futures.add(executor.submit(() -> {
					ready.countDown();
					try {
						start.await();
						transactionService.withdraw(account.accountNumber(), new AmountRequest(new BigDecimal("200.00")));
						succeeded.incrementAndGet();
					} catch (ConflictException ex) {
						if ("INSUFFICIENT_BALANCE".equals(ex.getErrorCode())) {
							insufficient.incrementAndGet();
						} else {
							synchronized (unexpected) {
								unexpected.add(ex);
							}
						}
					} catch (Throwable ex) {
						synchronized (unexpected) {
							unexpected.add(ex);
						}
					}
				}));
			}

			assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
			start.countDown();
			for (Future<?> future : futures) {
				future.get(30, TimeUnit.SECONDS);
			}
		}

		assertThat(unexpected).isEmpty();
		assertThat(succeeded.get()).isEqualTo(5);
		assertThat(insufficient.get()).isEqualTo(5);

		Account reloaded = accountRepository.findById(account.id()).orElseThrow();
		assertThat(reloaded.getBalance()).isEqualByComparingTo(new BigDecimal("0.00"));

		long withdrawalCount = transactionsForAccounts(List.of(account.id())).stream()
			.filter(tx -> tx.getType() == TransactionType.WITHDRAWAL)
			.count();
		assertThat(withdrawalCount).isEqualTo(5);
	}

	@Test
	void parallelOppositeTransfersHaveNoDeadlockAndPreserveTotal() throws Exception {
		AccountResponse accountA = createAccountWithBalance("1000.00");
		AccountResponse accountB = createAccountWithBalance("1000.00");
		int pairs = 10;
		int totalThreads = pairs * 2;
		CountDownLatch ready = new CountDownLatch(totalThreads);
		CountDownLatch start = new CountDownLatch(1);
		List<Throwable> errors = new ArrayList<>();

		try (ExecutorService executor = Executors.newFixedThreadPool(totalThreads)) {
			List<Future<?>> futures = new ArrayList<>();
			for (int i = 0; i < pairs; i++) {
				futures.add(executor.submit(() -> runTransfer(accountA.accountNumber(), accountB.accountNumber(), "10.00", ready, start, errors)));
				futures.add(executor.submit(() -> runTransfer(accountB.accountNumber(), accountA.accountNumber(), "15.00", ready, start, errors)));
			}

			assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
			start.countDown();
			for (Future<?> future : futures) {
				future.get(30, TimeUnit.SECONDS);
			}
		}

		assertThat(errors).isEmpty();

		Account reloadedA = accountRepository.findById(accountA.id()).orElseThrow();
		Account reloadedB = accountRepository.findById(accountB.id()).orElseThrow();
		assertThat(reloadedA.getBalance()).isEqualByComparingTo(new BigDecimal("1050.00"));
		assertThat(reloadedB.getBalance()).isEqualByComparingTo(new BigDecimal("950.00"));
		assertThat(reloadedA.getBalance().add(reloadedB.getBalance()))
			.isEqualByComparingTo(new BigDecimal("2000.00"));

		long transferCount = transactionsForAccounts(List.of(accountA.id(), accountB.id())).stream()
			.filter(tx -> tx.getType() == TransactionType.TRANSFER)
			.count();
		assertThat(transferCount).isEqualTo(20);
	}

	private void runTransfer(
		String from,
		String to,
		String amount,
		CountDownLatch ready,
		CountDownLatch start,
		List<Throwable> errors
	) {
		ready.countDown();
		try {
			start.await();
			transactionService.transfer(new TransferRequest(from, to, new BigDecimal(amount)));
		} catch (Throwable ex) {
			synchronized (errors) {
				errors.add(ex);
			}
		}
	}

	private AccountResponse createAccountWithBalance(String initialDeposit) {
		String email = "conc." + UUID.randomUUID() + "@example.com";
		CustomerResponse customer = customerService.createCustomer(
			new CreateCustomerRequest("Concurrency User", email, "9876543210")
		);
		createdCustomerIds.add(customer.id());

		AccountResponse account = accountService.openAccount(new CreateAccountRequest(customer.id(), AccountType.SAVINGS));
		createdAccountIds.add(account.id());

		transactionService.deposit(account.accountNumber(), new AmountRequest(new BigDecimal(initialDeposit)));
		return account;
	}

	private List<Transaction> transactionsForAccounts(List<Long> accountIds) {
		return transactionRepository.findAll().stream()
			.filter(tx -> (tx.getFromAccount() != null && accountIds.contains(tx.getFromAccount().getId()))
				|| (tx.getToAccount() != null && accountIds.contains(tx.getToAccount().getId())))
			.toList();
	}
}
