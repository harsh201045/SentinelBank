package com.sentinelbank.banking.domain;

import java.time.Instant;

import com.sentinelbank.banking.crypto.EncryptedStringConverter;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "customers")
public class Customer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "customer_number", nullable = false, unique = true, updatable = false)
    private String customerNumber;

    @Column(name = "full_name", nullable = false)
    private String fullName;

    private String email;

    /** Plain value in memory, AES-GCM ciphertext in the database. */
    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "aadhaar_encrypted", nullable = false)
    private String aadhaar;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "pan_encrypted", nullable = false)
    private String pan;

    @Column(name = "pan_hash", nullable = false, unique = true, length = 64)
    private String panHash;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "phone_encrypted", nullable = false)
    private String phone;

    @Column(nullable = false)
    private String branch;

    @Column(nullable = false)
    private boolean vip;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected Customer() {
        // for JPA
    }

    public Customer(String customerNumber, String fullName, String email, String aadhaar, String pan,
                    String panHash, String phone, String branch, boolean vip) {
        this.customerNumber = customerNumber;
        this.fullName = fullName;
        this.email = email;
        this.aadhaar = aadhaar;
        this.pan = pan;
        this.panHash = panHash;
        this.phone = phone;
        this.branch = branch;
        this.vip = vip;
    }

    public Long getId() { return id; }
    public String getCustomerNumber() { return customerNumber; }
    public String getFullName() { return fullName; }
    public String getEmail() { return email; }
    public String getAadhaar() { return aadhaar; }
    public String getPan() { return pan; }
    public String getPhone() { return phone; }
    public String getBranch() { return branch; }
    public boolean isVip() { return vip; }
    public Instant getCreatedAt() { return createdAt; }

    /** Never print PII, not even by accident in a log statement or debugger. */
    @Override
    public String toString() {
        return "Customer[" + customerNumber + ", branch=" + branch + "]";
    }
}
