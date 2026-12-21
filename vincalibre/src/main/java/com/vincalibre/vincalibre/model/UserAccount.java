package com.vincalibre.vincalibre.model;

import com.vincalibre.vincalibre.model.enums.AccountStatus;
import com.vincalibre.vincalibre.model.enums.Role;
import java.time.LocalDate;

public class UserAccount {

    private Integer accountId;
    private String fullName;
    private String email;
    private String passwordHash;
    private Role role;
    private AccountStatus accountStatus;
    private LocalDate membershipDate;

    public UserAccount() {
    }

    public UserAccount(Integer accountId, String fullName, String email, String passwordHash,
                       Role role, AccountStatus accountStatus, LocalDate membershipDate) {
        this.accountId = accountId;
        this.fullName = fullName;
        this.email = email;
        this.passwordHash = passwordHash;
        this.role = role;
        this.accountStatus = accountStatus;
        this.membershipDate = membershipDate;
    }

    public Integer getAccountId() { return accountId; }
    public void setAccountId(Integer accountId) { this.accountId = accountId; }

    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }

    public Role getRole() { return role; }
    public void setRole(Role role) { this.role = role; }

    public AccountStatus getAccountStatus() { return accountStatus; }
    public void setAccountStatus(AccountStatus accountStatus) { this.accountStatus = accountStatus; }

    public LocalDate getMembershipDate() { return membershipDate; }
    public void setMembershipDate(LocalDate membershipDate) { this.membershipDate = membershipDate; }
}
