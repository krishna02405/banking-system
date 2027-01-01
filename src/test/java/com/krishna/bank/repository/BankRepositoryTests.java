package com.krishna.bank.repository;

import com.krishna.bank.entity.Account;
import com.krishna.bank.entity.AccountStatus;
import com.krishna.bank.entity.AccountType;
import com.krishna.bank.entity.Customer;
import com.krishna.bank.entity.Transaction;
import com.krishna.bank.entity.TransactionType;
import jakarta.persistence.EntityManager;
import org.hibernate.engine.spi.SessionImplementor;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class BankRepositoryTests {

	@Autowired
	private CustomerRepository customerRepository;

	@Autowired
	private AccountRepository accountRepository;

	@Autowired
	private TransactionRepository transactionRepository;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private DataSource dataSource;

	@Test
	void testsAlwaysConnectToBankdbTest() throws SQLException {
		try (Connection connection = dataSource.getConnection()) {
			String url = connection.getMetaData().getURL();
			assertThat(url).contains("/bankdb_test");
		}
	}

	@Test
	void saveAndFindCustomer() {
		Customer saved = customerRepository.saveAndFlush(
			new Customer("Asha Rao", "asha@example.com", "9876543210")
		);
		entityManager.clear();

		assertThat(saved.getId()).isNotNull();
		assertThat(saved.getCreatedAt()).isNotNull();
		assertThat(customerRepository.existsByEmail("asha@example.com")).isTrue();
		assertThat(customerRepository.existsByEmail("missing@example.com")).isFalse();

		Customer loaded = customerRepository.findByEmail("asha@example.com").orElseThrow();
		assertThat(loaded.getName()).isEqualTo("Asha Rao");
		assertThat(loaded.getPhone()).isEqualTo("9876543210");
		assertThat(loaded.getCreatedAt()).isNotNull();
	}

	@Test
	void duplicateCustomerEmailIsRejected() {
		customerRepository.saveAndFlush(
			new Customer("First", "dup@example.com", "1111111111")
		);

		assertThatThrownBy(() -> customerRepository.saveAndFlush(
			new Customer("Second", "dup@example.com", "2222222222")
		)).isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void saveAccountUsesDefaultsAndFindsByAccountNumber() {
		Customer customer = customerRepository.saveAndFlush(
			new Customer("Ravi Kumar", "ravi@example.com", "9876500000")
		);
		Account saved = accountRepository.saveAndFlush(
			new Account("000123456789", AccountType.SAVINGS, customer)
		);
		entityManager.clear();

		assertThat(accountRepository.existsByAccountNumber("000123456789")).isTrue();
		assertThat(accountRepository.existsByAccountNumber("999999999999")).isFalse();

		Account loaded = accountRepository.findByAccountNumber("000123456789").orElseThrow();
		assertThat(loaded.getId()).isEqualTo(saved.getId());
		assertThat(loaded.getAccountNumber()).isEqualTo("000123456789");
		assertThat(loaded.getType()).isEqualTo(AccountType.SAVINGS);
		assertThat(loaded.getStatus()).isEqualTo(AccountStatus.ACTIVE);
		assertThat(loaded.getBalance()).isEqualByComparingTo(new BigDecimal("0.00"));
		assertThat(loaded.getBalance().scale()).isEqualTo(2);
		assertThat(loaded.getCustomer().getId()).isEqualTo(customer.getId());
		assertThat(loaded.getCreatedAt()).isNotNull();
	}

	@Test
	void duplicateAccountNumberIsRejected() {
		Customer customer = customerRepository.saveAndFlush(
			new Customer("Meera Nair", "meera@example.com", "9876511111")
		);
		accountRepository.saveAndFlush(new Account("123456789012", AccountType.SAVINGS, customer));

		assertThatThrownBy(() -> accountRepository.saveAndFlush(
			new Account("123456789012", AccountType.CURRENT, customer)
		)).isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void saveDepositWithdrawalAndTransferTransactions() {
		Customer customer = customerRepository.saveAndFlush(
			new Customer("Kiran Das", "kiran@example.com", "9876522222")
		);
		Account first = accountRepository.saveAndFlush(
			new Account("100000000001", AccountType.SAVINGS, customer)
		);
		Account second = accountRepository.saveAndFlush(
			new Account("100000000002", AccountType.CURRENT, customer)
		);

		Transaction deposit = transactionRepository.saveAndFlush(
			Transaction.deposit(first, new BigDecimal("500.00"))
		);
		Transaction withdrawal = transactionRepository.saveAndFlush(
			Transaction.withdrawal(first, new BigDecimal("125.50"))
		);
		Transaction transfer = transactionRepository.saveAndFlush(
			Transaction.transfer(first, second, new BigDecimal("200.25"))
		);
		entityManager.clear();

		Transaction loadedDeposit = transactionRepository.findById(deposit.getId()).orElseThrow();
		assertThat(loadedDeposit.getType()).isEqualTo(TransactionType.DEPOSIT);
		assertThat(loadedDeposit.getFromAccount()).isNull();
		assertThat(loadedDeposit.getToAccount().getId()).isEqualTo(first.getId());
		assertThat(loadedDeposit.getAmount()).isEqualByComparingTo(new BigDecimal("500.00"));
		assertThat(loadedDeposit.getCreatedAt()).isNotNull();

		Transaction loadedWithdrawal = transactionRepository.findById(withdrawal.getId()).orElseThrow();
		assertThat(loadedWithdrawal.getType()).isEqualTo(TransactionType.WITHDRAWAL);
		assertThat(loadedWithdrawal.getFromAccount().getId()).isEqualTo(first.getId());
		assertThat(loadedWithdrawal.getToAccount()).isNull();
		assertThat(loadedWithdrawal.getAmount()).isEqualByComparingTo(new BigDecimal("125.50"));

		Transaction loadedTransfer = transactionRepository.findById(transfer.getId()).orElseThrow();
		assertThat(loadedTransfer.getType()).isEqualTo(TransactionType.TRANSFER);
		assertThat(loadedTransfer.getFromAccount().getId()).isEqualTo(first.getId());
		assertThat(loadedTransfer.getToAccount().getId()).isEqualTo(second.getId());
		assertThat(loadedTransfer.getAmount()).isEqualByComparingTo(new BigDecimal("200.25"));
	}

	@Test
	void schemaContainsExpectedColumnsAndIndexes() throws SQLException {
		try (Connection connection = dataSource.getConnection()) {
			assertThat(columnType(connection, "accounts", "account_number")).isEqualTo("varchar(12)");
			assertThat(columnType(connection, "accounts", "balance")).isEqualTo("decimal(19,2)");
			assertThat(columnType(connection, "transactions", "amount")).isEqualTo("decimal(19,2)");

			Set<String> transactionIndexes = indexNames(connection, "transactions");
			assertThat(transactionIndexes).contains(
				"idx_transactions_from_account_created",
				"idx_transactions_to_account_created",
				"idx_transactions_created_at"
			);

			Set<String> customerIndexes = indexNames(connection, "customers");
			assertThat(customerIndexes).contains("uk_customers_email");

			Set<String> accountIndexes = indexNames(connection, "accounts");
			assertThat(accountIndexes).contains("uk_accounts_account_number", "idx_accounts_customer_id");
		}
	}

	@Test
	void findIdsByAccountNumberInReturnsProjectionsWithoutLoadingEntities() {
		Customer customer = customerRepository.saveAndFlush(
			new Customer("Deepa Menon", "deepa@example.com", "9876533333")
		);
		Account first = accountRepository.saveAndFlush(
			new Account("200000000001", AccountType.SAVINGS, customer)
		);
		Account second = accountRepository.saveAndFlush(
			new Account("200000000002", AccountType.CURRENT, customer)
		);
		entityManager.clear();

		List<AccountIdView> views = accountRepository.findIdsByAccountNumberIn(
			List.of("200000000001", "200000000002", "999999999999")
		);

		assertThat(views).containsExactlyInAnyOrder(
			new AccountIdView(first.getId(), "200000000001"),
			new AccountIdView(second.getId(), "200000000002")
		);
		int managedCount = entityManager.unwrap(SessionImplementor.class)
			.getPersistenceContext()
			.getNumberOfManagedEntities();
		assertThat(managedCount).isZero();
	}

	@Test
	void pessimisticWriteLockQueriesLoadAndPersistBalanceChanges() {
		Customer customer = customerRepository.saveAndFlush(
			new Customer("Nikhil Joshi", "nikhil@example.com", "9876544444")
		);
		Account saved = accountRepository.saveAndFlush(
			new Account("300000000001", AccountType.SAVINGS, customer)
		);
		entityManager.clear();

		Account lockedByNumber = accountRepository.findByAccountNumberForUpdate("300000000001").orElseThrow();
		lockedByNumber.credit(new BigDecimal("250.00"));
		accountRepository.flush();
		entityManager.clear();

		Account lockedById = accountRepository.findByIdForUpdate(saved.getId()).orElseThrow();
		assertThat(lockedById.getBalance()).isEqualByComparingTo(new BigDecimal("250.00"));
		lockedById.debit(new BigDecimal("100.00"));
		accountRepository.flush();
		entityManager.clear();

		Account reloaded = accountRepository.findById(saved.getId()).orElseThrow();
		assertThat(reloaded.getBalance()).isEqualByComparingTo(new BigDecimal("150.00"));
	}

	private String columnType(Connection connection, String table, String column) throws SQLException {
		String sql = """
			SELECT COLUMN_TYPE
			FROM INFORMATION_SCHEMA.COLUMNS
			WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND COLUMN_NAME = ?
			""";
		try (PreparedStatement ps = connection.prepareStatement(sql)) {
			ps.setString(1, table);
			ps.setString(2, column);
			try (ResultSet rs = ps.executeQuery()) {
				assertThat(rs.next()).isTrue();
				return rs.getString(1).toLowerCase();
			}
		}
	}

	private Set<String> indexNames(Connection connection, String table) throws SQLException {
		Set<String> names = new HashSet<>();
		String sql = """
			SELECT DISTINCT INDEX_NAME
			FROM INFORMATION_SCHEMA.STATISTICS
			WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?
			""";
		try (PreparedStatement ps = connection.prepareStatement(sql)) {
			ps.setString(1, table);
			try (ResultSet rs = ps.executeQuery()) {
				while (rs.next()) {
					names.add(rs.getString(1));
				}
			}
		}
		return names;
	}
}
