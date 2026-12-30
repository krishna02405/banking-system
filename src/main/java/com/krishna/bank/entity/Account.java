package com.krishna.bank.entity;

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
}
