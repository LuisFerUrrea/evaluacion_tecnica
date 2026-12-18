package com.ias.evaluacion_tecnica.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Table(name = "accounts")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Account {

    @Id
    @Column(name = "account_number", length = 20)
    private String accountNumber;

    @Column(name = "client_id", nullable = false, length = 30)
    private String clientId;

    @Column(name = "type", nullable = false, length = 20)
    private String type;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private AccountStatus status;

    @Column(name = "accounting_balance", nullable = false, precision = 19, scale = 2)
    private BigDecimal accountingBalance;

    @Column(name = "clearing_balance", nullable = false, precision = 19, scale = 2)
    private BigDecimal clearingBalance;

    @Column(name = "held_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal heldAmount;

    @Column(name = "gmf_exempt", nullable = false)
    private boolean gmfExempt;

    public BigDecimal availableBalance() {
        return accountingBalance.subtract(clearingBalance).subtract(heldAmount);
    }
}

