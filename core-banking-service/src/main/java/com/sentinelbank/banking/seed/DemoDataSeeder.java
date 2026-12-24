package com.sentinelbank.banking.seed;

import java.math.BigDecimal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.sentinelbank.banking.crypto.BlindIndex;
import com.sentinelbank.banking.domain.Account;
import com.sentinelbank.banking.domain.AccountType;
import com.sentinelbank.banking.domain.Customer;
import com.sentinelbank.banking.repository.AccountRepository;
import com.sentinelbank.banking.repository.CustomerRepository;

/**
 * Creates demo customers on first start (only if the table is empty).
 * Seeded in Java, not SQL, because the PII must be encrypted with the
 * runtime key, which a static SQL file can't do.
 *
 * All people and numbers below are made up.
 */
@Component
@ConditionalOnProperty(name = "sentinelbank.seed.enabled", havingValue = "true")
public class DemoDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    private final CustomerRepository customers;
    private final AccountRepository accounts;
    private final BlindIndex blindIndex;

    public DemoDataSeeder(CustomerRepository customers, AccountRepository accounts, BlindIndex blindIndex) {
        this.customers = customers;
        this.accounts = accounts;
        this.blindIndex = blindIndex;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (customers.count() > 0) {
            return;
        }
        // ---- MUMBAI ----
        customer("C1001", "Aarav Sharma", "aarav.sharma@example.com", "483920175634", "AKRPS4821K", "9820011223", "MUMBAI", false,
                account("SB10010001", AccountType.SAVINGS, "185000.00"),
                account("SB10010002", AccountType.CURRENT, "920000.00"));
        customer("C1002", "Meera Nair", "meera.nair@example.com", "720394856102", "BNMPN7302L", "9833044556", "MUMBAI", false,
                account("SB10020001", AccountType.SAVINGS, "64000.50"));
        customer("C1003", "Kabir Malhotra", "kabir.m@example.com", "391028475610", "CQZPM1094M", "9819077889", "MUMBAI", true,
                account("SB10030001", AccountType.SAVINGS, "48500000.00"));
        customer("C1004", "Fatima Shaikh", "fatima.shaikh@example.com", "604918273546", "DFHPS5523N", "9867001122", "MUMBAI", false,
                account("SB10040001", AccountType.SAVINGS, "12500.00"));

        // ---- PUNE ----
        customer("C2001", "Rohan Kulkarni", "rohan.k@example.com", "815263940172", "EGKPK6612P", "9822033445", "PUNE", false,
                account("SB20010001", AccountType.SAVINGS, "305000.00"));
        customer("C2002", "Sneha Joshi", "sneha.joshi@example.com", "260739184605", "FJLPJ2287Q", "9890066778", "PUNE", true,
                account("SB20020001", AccountType.CURRENT, "12750000.00"));

        log.info("Seeded {} demo customers and {} accounts", customers.count(), accounts.count());
    }

    private void customer(String number, String name, String email, String aadhaar, String pan, String phone,
                          String branch, boolean vip, AccountSeed... accountSeeds) {
        Customer customer = customers.save(
                new Customer(number, name, email, aadhaar, pan, blindIndex.of(pan), phone, branch, vip));
        for (AccountSeed seed : accountSeeds) {
            accounts.save(new Account(seed.number(), customer, seed.type(), new BigDecimal(seed.balance())));
        }
    }

    private static AccountSeed account(String number, AccountType type, String balance) {
        return new AccountSeed(number, type, balance);
    }

    private record AccountSeed(String number, AccountType type, String balance) {
    }
}
