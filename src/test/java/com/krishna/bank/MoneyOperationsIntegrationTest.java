package com.krishna.bank;

import com.krishna.bank.dto.AccountResponse;
import com.krishna.bank.dto.AmountRequest;
import com.krishna.bank.dto.CreateAccountRequest;
import com.krishna.bank.dto.CreateCustomerRequest;
import com.krishna.bank.dto.CustomerResponse;
import com.krishna.bank.entity.Account;
import com.krishna.bank.entity.AccountStatus;
import com.krishna.bank.entity.AccountType;
import com.krishna.bank.entity.Transaction;
import com.krishna.bank.entity.TransactionType;
import com.krishna.bank.repository.AccountRepository;
import com.krishna.bank.repository.TransactionRepository;
import com.krishna.bank.service.AccountService;
import com.krishna.bank.service.CustomerService;
import com.krishna.bank.service.TransactionService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class MoneyOperationsIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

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

	@Test
	void deposit500IntoEmptyAccountUpdatesBalanceAndCreatesOneRecord() throws Exception {
		AccountResponse account = createSavingsAccount("deposit.t1@example.com");

		mockMvc.perform(post("/api/accounts/" + account.accountNumber() + "/deposit")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"amount":500}
					"""))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.type").value("DEPOSIT"))
			.andExpect(jsonPath("$.amount").value(500.00))
			.andExpect(jsonPath("$.fromAccountNumber").isEmpty())
			.andExpect(jsonPath("$.toAccountNumber").value(account.accountNumber()))
			.andExpect(jsonPath("$.balanceAfter").value(500.00));

		mockMvc.perform(get("/api/accounts/" + account.accountNumber()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.balance").value(500.00));

		List<Transaction> records = transactionsForAccount(account.id());
		assertThat(records).hasSize(1);
		assertThat(records.getFirst().getType()).isEqualTo(TransactionType.DEPOSIT);
		assertThat(records.getFirst().getAmount()).isEqualByComparingTo(new BigDecimal("500.00"));
	}

	@Test
	void depositInvalidAmountsReturns400AndLeavesBalanceUnchanged() throws Exception {
		AccountResponse account = createSavingsAccount("deposit.t2@example.com");

		for (String invalidAmount : List.of("0", "-1", "10.555")) {
			mockMvc.perform(post("/api/accounts/" + account.accountNumber() + "/deposit")
					.contentType(MediaType.APPLICATION_JSON)
					.content("{\"amount\":" + invalidAmount + "}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"));
		}

		Account reloaded = accountRepository.findByAccountNumber(account.accountNumber()).orElseThrow();
		assertThat(reloaded.getBalance()).isEqualByComparingTo(new BigDecimal("0.00"));
		assertThat(transactionsForAccount(account.id())).isEmpty();
	}

	@Test
	void depositIntoFrozenAccountReturns409AndLeavesBalanceUnchanged() throws Exception {
		AccountResponse account = createSavingsAccount("deposit.t9.frozen@example.com");
		updateAccountStatus(account.accountNumber(), AccountStatus.FROZEN);

		mockMvc.perform(post("/api/accounts/" + account.accountNumber() + "/deposit")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"amount":100.00}
					"""))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.status").value(409))
			.andExpect(jsonPath("$.errorCode").value("ACCOUNT_NOT_ACTIVE"));

		Account reloaded = accountRepository.findByAccountNumber(account.accountNumber()).orElseThrow();
		assertThat(reloaded.getBalance()).isEqualByComparingTo(new BigDecimal("0.00"));
		assertThat(transactionsForAccount(account.id())).isEmpty();
	}

	@Test
	void depositIntoClosedAccountReturns409AndLeavesBalanceUnchanged() throws Exception {
		AccountResponse account = createSavingsAccount("deposit.t9.closed@example.com");
		updateAccountStatus(account.accountNumber(), AccountStatus.CLOSED);

		mockMvc.perform(post("/api/accounts/" + account.accountNumber() + "/deposit")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"amount":100.00}
					"""))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.status").value(409))
			.andExpect(jsonPath("$.errorCode").value("ACCOUNT_NOT_ACTIVE"));

		Account reloaded = accountRepository.findByAccountNumber(account.accountNumber()).orElseThrow();
		assertThat(reloaded.getBalance()).isEqualByComparingTo(new BigDecimal("0.00"));
		assertThat(transactionsForAccount(account.id())).isEmpty();
	}

	@Test
	void withdrawExactBalanceLeavesZeroAndCreatesOneRecord() throws Exception {
		AccountResponse account = createFundedAccount("withdraw.t3@example.com", "500.00");

		mockMvc.perform(post("/api/accounts/" + account.accountNumber() + "/withdraw")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"amount":500}
					"""))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.type").value("WITHDRAWAL"))
			.andExpect(jsonPath("$.amount").value(500.00))
			.andExpect(jsonPath("$.fromAccountNumber").value(account.accountNumber()))
			.andExpect(jsonPath("$.toAccountNumber").isEmpty())
			.andExpect(jsonPath("$.balanceAfter").value(0.00));

		Account reloaded = accountRepository.findByAccountNumber(account.accountNumber()).orElseThrow();
		assertThat(reloaded.getBalance()).isEqualByComparingTo(new BigDecimal("0.00"));
		assertThat(transactionsForAccount(account.id()).stream()
			.filter(tx -> tx.getType() == TransactionType.WITHDRAWAL)).hasSize(1);
	}

	@Test
	void withdrawMoreThanBalanceReturns409AndLeavesBalanceUnchanged() throws Exception {
		AccountResponse account = createFundedAccount("withdraw.t4@example.com", "500.00");

		mockMvc.perform(post("/api/accounts/" + account.accountNumber() + "/withdraw")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"amount":500.01}
					"""))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.status").value(409))
			.andExpect(jsonPath("$.errorCode").value("INSUFFICIENT_BALANCE"));

		Account reloaded = accountRepository.findByAccountNumber(account.accountNumber()).orElseThrow();
		assertThat(reloaded.getBalance()).isEqualByComparingTo(new BigDecimal("500.00"));
		assertThat(transactionsForAccount(account.id()).stream()
			.filter(tx -> tx.getType() == TransactionType.WITHDRAWAL)).isEmpty();
	}

	@Test
	void withdrawFromFrozenAccountReturns409AndLeavesBalanceUnchanged() throws Exception {
		AccountResponse account = createFundedAccount("withdraw.t9.frozen@example.com", "100.00");
		updateAccountStatus(account.accountNumber(), AccountStatus.FROZEN);

		mockMvc.perform(post("/api/accounts/" + account.accountNumber() + "/withdraw")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"amount":50.00}
					"""))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.status").value(409))
			.andExpect(jsonPath("$.errorCode").value("ACCOUNT_NOT_ACTIVE"));

		Account reloaded = accountRepository.findByAccountNumber(account.accountNumber()).orElseThrow();
		assertThat(reloaded.getBalance()).isEqualByComparingTo(new BigDecimal("100.00"));
	}

	@Test
	void withdrawFromClosedAccountReturns409AndLeavesBalanceUnchanged() throws Exception {
		AccountResponse account = createSavingsAccount("withdraw.t9.closed@example.com");
		updateAccountStatus(account.accountNumber(), AccountStatus.CLOSED);

		mockMvc.perform(post("/api/accounts/" + account.accountNumber() + "/withdraw")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"amount":10.00}
					"""))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.status").value(409))
			.andExpect(jsonPath("$.errorCode").value("ACCOUNT_NOT_ACTIVE"));

		Account reloaded = accountRepository.findByAccountNumber(account.accountNumber()).orElseThrow();
		assertThat(reloaded.getBalance()).isEqualByComparingTo(new BigDecimal("0.00"));
	}

	@Test
	void validTransferUpdatesBothBalancesAndCreatesOneRecord() throws Exception {
		AccountResponse from = createFundedAccount("transfer.t5.from@example.com", "500.00");
		AccountResponse to = createSavingsAccount("transfer.t5.to@example.com");

		mockMvc.perform(post("/api/transfers")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"fromAccount":"%s","toAccount":"%s","amount":200}
					""".formatted(from.accountNumber(), to.accountNumber())))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.type").value("TRANSFER"))
			.andExpect(jsonPath("$.amount").value(200.00))
			.andExpect(jsonPath("$.fromAccountNumber").value(from.accountNumber()))
			.andExpect(jsonPath("$.toAccountNumber").value(to.accountNumber()))
			.andExpect(jsonPath("$.balanceAfter").isEmpty());

		assertThat(accountRepository.findByAccountNumber(from.accountNumber()).orElseThrow().getBalance())
			.isEqualByComparingTo(new BigDecimal("300.00"));
		assertThat(accountRepository.findByAccountNumber(to.accountNumber()).orElseThrow().getBalance())
			.isEqualByComparingTo(new BigDecimal("200.00"));
		assertThat(transactionsForAccount(from.id()).stream()
			.filter(tx -> tx.getType() == TransactionType.TRANSFER)).hasSize(1);
	}

	@Test
	void transferWithInsufficientBalanceReturns409AndChangesNeitherAccount() throws Exception {
		AccountResponse from = createFundedAccount("transfer.t6.from@example.com", "100.00");
		AccountResponse to = createSavingsAccount("transfer.t6.to@example.com");

		mockMvc.perform(post("/api/transfers")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"fromAccount":"%s","toAccount":"%s","amount":150.00}
					""".formatted(from.accountNumber(), to.accountNumber())))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.status").value(409))
			.andExpect(jsonPath("$.errorCode").value("INSUFFICIENT_BALANCE"));

		assertThat(accountRepository.findByAccountNumber(from.accountNumber()).orElseThrow().getBalance())
			.isEqualByComparingTo(new BigDecimal("100.00"));
		assertThat(accountRepository.findByAccountNumber(to.accountNumber()).orElseThrow().getBalance())
			.isEqualByComparingTo(new BigDecimal("0.00"));
		assertThat(transactionsForAccount(from.id()).stream()
			.filter(tx -> tx.getType() == TransactionType.TRANSFER)).isEmpty();
	}

	@Test
	void transferToSameAccountReturns400AndLeavesBalanceUnchanged() throws Exception {
		AccountResponse account = createFundedAccount("transfer.t7@example.com", "200.00");

		mockMvc.perform(post("/api/transfers")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"fromAccount":"%s","toAccount":"%s","amount":50.00}
					""".formatted(account.accountNumber(), account.accountNumber())))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.errorCode").value("SAME_ACCOUNT_TRANSFER"));

		assertThat(accountRepository.findByAccountNumber(account.accountNumber()).orElseThrow().getBalance())
			.isEqualByComparingTo(new BigDecimal("200.00"));
	}

	@Test
	void transferToMissingAccountReturns404AndLeavesSourceUnchanged() throws Exception {
		AccountResponse from = createFundedAccount("transfer.t8@example.com", "200.00");

		mockMvc.perform(post("/api/transfers")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"fromAccount":"%s","toAccount":"999999999999","amount":50.00}
					""".formatted(from.accountNumber())))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.status").value(404))
			.andExpect(jsonPath("$.errorCode").value("ACCOUNT_NOT_FOUND"));

		assertThat(accountRepository.findByAccountNumber(from.accountNumber()).orElseThrow().getBalance())
			.isEqualByComparingTo(new BigDecimal("200.00"));
	}

	@Test
	void transferFromFrozenSourceReturns409AndChangesNeitherAccount() throws Exception {
		AccountResponse from = createFundedAccount("transfer.t9.srcfrozen.from@example.com", "200.00");
		AccountResponse to = createSavingsAccount("transfer.t9.srcfrozen.to@example.com");
		updateAccountStatus(from.accountNumber(), AccountStatus.FROZEN);

		mockMvc.perform(post("/api/transfers")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"fromAccount":"%s","toAccount":"%s","amount":50.00}
					""".formatted(from.accountNumber(), to.accountNumber())))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.status").value(409))
			.andExpect(jsonPath("$.errorCode").value("ACCOUNT_NOT_ACTIVE"));

		assertThat(accountRepository.findByAccountNumber(from.accountNumber()).orElseThrow().getBalance())
			.isEqualByComparingTo(new BigDecimal("200.00"));
		assertThat(accountRepository.findByAccountNumber(to.accountNumber()).orElseThrow().getBalance())
			.isEqualByComparingTo(new BigDecimal("0.00"));
	}

	@Test
	void transferToFrozenDestinationReturns409AndChangesNeitherAccount() throws Exception {
		AccountResponse from = createFundedAccount("transfer.t9.dstfrozen.from@example.com", "200.00");
		AccountResponse to = createSavingsAccount("transfer.t9.dstfrozen.to@example.com");
		updateAccountStatus(to.accountNumber(), AccountStatus.FROZEN);

		mockMvc.perform(post("/api/transfers")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"fromAccount":"%s","toAccount":"%s","amount":50.00}
					""".formatted(from.accountNumber(), to.accountNumber())))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.status").value(409))
			.andExpect(jsonPath("$.errorCode").value("ACCOUNT_NOT_ACTIVE"));

		assertThat(accountRepository.findByAccountNumber(from.accountNumber()).orElseThrow().getBalance())
			.isEqualByComparingTo(new BigDecimal("200.00"));
		assertThat(accountRepository.findByAccountNumber(to.accountNumber()).orElseThrow().getBalance())
			.isEqualByComparingTo(new BigDecimal("0.00"));
	}

	@Test
	void transferToClosedDestinationReturns409AndChangesNeitherAccount() throws Exception {
		AccountResponse from = createFundedAccount("transfer.t9.dstclosed.from@example.com", "200.00");
		AccountResponse to = createSavingsAccount("transfer.t9.dstclosed.to@example.com");
		updateAccountStatus(to.accountNumber(), AccountStatus.CLOSED);

		mockMvc.perform(post("/api/transfers")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{"fromAccount":"%s","toAccount":"%s","amount":50.00}
					""".formatted(from.accountNumber(), to.accountNumber())))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.status").value(409))
			.andExpect(jsonPath("$.errorCode").value("ACCOUNT_NOT_ACTIVE"));

		assertThat(accountRepository.findByAccountNumber(from.accountNumber()).orElseThrow().getBalance())
			.isEqualByComparingTo(new BigDecimal("200.00"));
		assertThat(accountRepository.findByAccountNumber(to.accountNumber()).orElseThrow().getBalance())
			.isEqualByComparingTo(new BigDecimal("0.00"));
	}

	private AccountResponse createSavingsAccount(String email) {
		CustomerResponse customer = customerService.createCustomer(
			new CreateCustomerRequest("Test User", email, "9876543210")
		);
		return accountService.openAccount(new CreateAccountRequest(customer.id(), AccountType.SAVINGS));
	}

	private AccountResponse createFundedAccount(String email, String initialDeposit) {
		AccountResponse account = createSavingsAccount(email);
		transactionService.deposit(account.accountNumber(), new AmountRequest(new BigDecimal(initialDeposit)));
		entityManager.flush();
		entityManager.clear();
		return account;
	}

	private void updateAccountStatus(String accountNumber, AccountStatus status) {
		entityManager.createQuery("UPDATE Account a SET a.status = :status WHERE a.accountNumber = :number")
			.setParameter("status", status)
			.setParameter("number", accountNumber)
			.executeUpdate();
		entityManager.clear();
	}

	private List<Transaction> transactionsForAccount(Long accountId) {
		return transactionRepository.findAll().stream()
			.filter(tx -> (tx.getFromAccount() != null && accountId.equals(tx.getFromAccount().getId()))
				|| (tx.getToAccount() != null && accountId.equals(tx.getToAccount().getId())))
			.toList();
	}
}
