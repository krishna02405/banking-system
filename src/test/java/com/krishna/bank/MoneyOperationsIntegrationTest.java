package com.krishna.bank;

import com.krishna.bank.dto.AccountResponse;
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

	private AccountResponse createSavingsAccount(String email) {
		CustomerResponse customer = customerService.createCustomer(
			new CreateCustomerRequest("Test User", email, "9876543210")
		);
		return accountService.openAccount(new CreateAccountRequest(customer.id(), AccountType.SAVINGS));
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
