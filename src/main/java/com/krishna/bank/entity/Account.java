package com.krishna.bank.entity;

import com.krishna.bank.exception.BadRequestException;
import com.krishna.bank.exception.ConflictException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

@Entity
@Table(
	name = "accounts",
	uniqueConstraints = @UniqueConstraint(name = "uk_accounts_account_number", columnNames = "account_number"),
	indexes = @Index(name = "idx_accounts_customer_id", columnList = "customer_id")
)
public class Account {

	private static final BigDecimal INITIAL_BALANCE = new BigDecimal("0.00");
	public static final BigDecimal MAX_BALANCE = new BigDecimal("99999999999999999.99");

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "account_number", nullable = false, updatable = false, length = 12)
	private String accountNumber;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 20)
	private AccountType type;

	@Column(nullable = false, precision = 19, scale = 2)
	private BigDecimal balance;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private AccountStatus status;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "customer_id", nullable = false, updatable = false, foreignKey = @ForeignKey(name = "fk_accounts_customer"))
	private Customer customer;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected Account() {
		// Required by JPA.
	}

	public Account(String accountNumber, AccountType type, Customer customer) {
		this.accountNumber = Objects.requireNonNull(accountNumber, "accountNumber must not be null");
		this.type = Objects.requireNonNull(type, "type must not be null");
		this.customer = Objects.requireNonNull(customer, "customer must not be null");
		this.balance = INITIAL_BALANCE;
		this.status = AccountStatus.ACTIVE;
	}

	@PrePersist
	void onCreate() {
		if (this.balance == null) {
			this.balance = INITIAL_BALANCE;
		}
		if (this.status == null) {
			this.status = AccountStatus.ACTIVE;
		}
		if (this.createdAt == null) {
			this.createdAt = Instant.now();
		}
	}

	public Long getId() {
		return id;
	}

	public String getAccountNumber() {
		return accountNumber;
	}

	public AccountType getType() {
		return type;
	}

	public BigDecimal getBalance() {
		return balance;
	}

	public AccountStatus getStatus() {
		return status;
	}

	public Customer getCustomer() {
		return customer;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public void credit(BigDecimal amount) {
		BigDecimal normalized = validateAmount(amount);
		ensureActive();

		BigDecimal updated = this.balance.add(normalized);
		if (updated.compareTo(MAX_BALANCE) > 0) {
			throw new ConflictException(
				"BALANCE_LIMIT_EXCEEDED",
				"Resulting balance exceeds maximum supported limit"
			);
		}
		this.balance = updated;
	}

	public void debit(BigDecimal amount) {
		BigDecimal normalized = validateAmount(amount);
		ensureActive();

		if (this.balance.compareTo(normalized) < 0) {
			throw new ConflictException(
				"INSUFFICIENT_BALANCE",
				"Insufficient balance for withdrawal or transfer"
			);
		}
		this.balance = this.balance.subtract(normalized);
	}

	private void ensureActive() {
		if (this.status != AccountStatus.ACTIVE) {
			throw new ConflictException(
				"ACCOUNT_NOT_ACTIVE",
				"Account is " + this.status + " and cannot send or receive money"
			);
		}
	}

	private static BigDecimal validateAmount(BigDecimal amount) {
		if (amount == null) {
			throw new BadRequestException("INVALID_AMOUNT", "Amount is required");
		}
		if (amount.scale() > 2) {
			throw new BadRequestException("INVALID_AMOUNT", "Amount must have at most 2 decimal places");
		}
		if (amount.compareTo(BigDecimal.ZERO) <= 0) {
			throw new BadRequestException("INVALID_AMOUNT", "Amount must be greater than 0");
		}
		if (amount.compareTo(MAX_BALANCE) > 0) {
			throw new BadRequestException("INVALID_AMOUNT", "Amount exceeds maximum allowed value");
		}
		return amount.setScale(2);
	}
}
