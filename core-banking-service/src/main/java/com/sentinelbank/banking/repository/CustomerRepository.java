package com.sentinelbank.banking.repository;

import java.util.Collection;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import com.sentinelbank.banking.domain.Customer;

public interface CustomerRepository extends JpaRepository<Customer, Long> {

    Optional<Customer> findByCustomerNumber(String customerNumber);

    /** Lookup through the blind index: we search by HMAC, never by the PAN itself. */
    Optional<Customer> findByPanHash(String panHash);

    Page<Customer> findByBranchIn(Collection<String> branches, Pageable pageable);
}
