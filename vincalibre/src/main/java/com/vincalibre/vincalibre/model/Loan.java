package com.vincalibre.vincalibre.model;

import java.time.LocalDate;
import java.time.LocalDateTime;

public class Loan {

    private Integer loanId;
    private Integer copyId;
    private Integer memberId;
    private Integer issuedBy;
    private LocalDateTime checkoutDate;
    private LocalDate dueDate;
    private LocalDateTime returnDate;
    private short renewalCount;

    public Loan() {
    }

    public Loan(Integer loanId, Integer copyId, Integer memberId, Integer issuedBy,
                LocalDateTime checkoutDate, LocalDate dueDate, LocalDateTime returnDate, short renewalCount) {
        this.loanId = loanId;
        this.copyId = copyId;
        this.memberId = memberId;
        this.issuedBy = issuedBy;
        this.checkoutDate = checkoutDate;
        this.dueDate = dueDate;
        this.returnDate = returnDate;
        this.renewalCount = renewalCount;
    }

    public Integer getLoanId() { return loanId; }
    public void setLoanId(Integer loanId) { this.loanId = loanId; }

    public Integer getCopyId() { return copyId; }
    public void setCopyId(Integer copyId) { this.copyId = copyId; }

    public Integer getMemberId() { return memberId; }
    public void setMemberId(Integer memberId) { this.memberId = memberId; }

    public Integer getIssuedBy() { return issuedBy; }
    public void setIssuedBy(Integer issuedBy) { this.issuedBy = issuedBy; }

    public LocalDateTime getCheckoutDate() { return checkoutDate; }
    public void setCheckoutDate(LocalDateTime checkoutDate) { this.checkoutDate = checkoutDate; }

    public LocalDate getDueDate() { return dueDate; }
    public void setDueDate(LocalDate dueDate) { this.dueDate = dueDate; }

    public LocalDateTime getReturnDate() { return returnDate; }
    public void setReturnDate(LocalDateTime returnDate) { this.returnDate = returnDate; }

    public short getRenewalCount() { return renewalCount; }
    public void setRenewalCount(short renewalCount) { this.renewalCount = renewalCount; }
}
