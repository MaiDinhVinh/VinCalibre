package com.vincalibre.vincalibre.service;

import com.vincalibre.vincalibre.config.AuditContextHelper;
import com.vincalibre.vincalibre.dto.common.PageResponse;
import com.vincalibre.vincalibre.dto.loan.CheckoutRequest;
import com.vincalibre.vincalibre.dto.loan.LoanResponse;
import com.vincalibre.vincalibre.dto.loan.ReturnResponse;
import com.vincalibre.vincalibre.exception.BusinessRuleException;
import com.vincalibre.vincalibre.exception.ForbiddenOperationException;
import com.vincalibre.vincalibre.exception.ResourceNotFoundException;
import com.vincalibre.vincalibre.model.Loan;
import com.vincalibre.vincalibre.repository.LoanRepository;
import com.vincalibre.vincalibre.repository.ReservationRepository;
import com.vincalibre.vincalibre.security.CustomUserDetails;
import com.vincalibre.vincalibre.security.SecurityUtils;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LoanService {

    private static final int RENEWAL_EXTENSION_DAYS = 14;
    private static final int MAX_RENEWALS = 1;

    private final LoanRepository loanRepository;
    private final ReservationRepository reservationRepository;
    private final AuditContextHelper auditContextHelper;

    public LoanService(LoanRepository loanRepository,
                       ReservationRepository reservationRepository,
                       AuditContextHelper auditContextHelper) {
        this.loanRepository = loanRepository;
        this.reservationRepository = reservationRepository;
        this.auditContextHelper = auditContextHelper;
    }

    /**
     * Delegates checkout validation, row locking, reservation fulfillment, and loan insertion
     * to the atomic MySQL stored procedure {@code sp_checkout_book}.
     */
    public LoanResponse checkout(CheckoutRequest request, Integer issuingStaffId) {
        Integer loanId = loanRepository.callCheckoutProcedure(
                request.copyId(), request.memberId(), issuingStaffId);
        if (loanId == null) {
            throw new BusinessRuleException("Checkout could not be completed.");
        }
        return loanRepository.findDetailById(loanId)
                .orElseThrow(() -> new ResourceNotFoundException("Created loan not found: " + loanId));
    }

    /**
     * Delegates book return to the atomic MySQL stored procedure {@code sp_return_book}.
     */
    public ReturnResponse returnLoan(Integer loanId, Integer staffActorId) {
        LoanRepository.ReturnProcResult procResult = loanRepository.callReturnProcedure(loanId, staffActorId);
        LoanResponse loan = loanRepository.findDetailById(loanId)
                .orElseThrow(() -> new ResourceNotFoundException("Loan not found: " + loanId));
        return new ReturnResponse(loan, procResult.hasPendingReservation(), procResult.nextMemberId());
    }

    /**
     * Renews an active loan once (+14 days from its current due date) if:
     * <ul>
     *   <li>Requester is staff or the loan's owning member</li>
     *   <li>Loan is still active (not returned)</li>
     *   <li>Loan has not already been renewed</li>
     *   <li>Loan is not overdue</li>
     *   <li>No other member holds a pending reservation for the same book</li>
     * </ul>
     */
    @Transactional
    public LoanResponse renewLoan(Integer loanId, CustomUserDetails requester) {
        Loan loan = loanRepository.findEntityByIdForUpdate(loanId)
                .orElseThrow(() -> new ResourceNotFoundException("Loan not found: " + loanId));

        if (!SecurityUtils.isStaff(requester) && !requester.getAccountId().equals(loan.getMemberId())) {
            throw new ForbiddenOperationException("Members may only renew their own loans.");
        }
        if (loan.getReturnDate() != null) {
            throw new BusinessRuleException("Cannot renew a loan that has already been returned.");
        }
        if (loan.getRenewalCount() >= MAX_RENEWALS) {
            throw new BusinessRuleException("This loan has already reached the maximum renewal limit (1).");
        }
        if (loan.getDueDate().isBefore(LocalDate.now())) {
            throw new BusinessRuleException("Overdue loans cannot be renewed.");
        }

        Integer bookId = loanRepository.findBookIdByCopyId(loan.getCopyId());
        if (reservationRepository.existsPendingForBookByOtherMember(bookId, loan.getMemberId())) {
            throw new BusinessRuleException(
                    "This loan cannot be renewed because another member has a pending reservation for this title.");
        }

        LocalDate newDueDate = loan.getDueDate().plusDays(RENEWAL_EXTENSION_DAYS);

        auditContextHelper.setActor(requester.getAccountId());
        try {
            int updated = loanRepository.renewLoan(loanId, newDueDate);
            if (updated == 0) {
                throw new BusinessRuleException("Loan could not be renewed.");
            }
        } finally {
            auditContextHelper.clearActor();
        }

        return loanRepository.findDetailById(loanId)
                .orElseThrow(() -> new ResourceNotFoundException("Loan not found: " + loanId));
    }

    public LoanResponse findById(Integer loanId, CustomUserDetails requester) {
        LoanResponse loan = loanRepository.findDetailById(loanId)
                .orElseThrow(() -> new ResourceNotFoundException("Loan not found: " + loanId));
        if (!SecurityUtils.isStaff(requester) && !requester.getAccountId().equals(loan.memberId())) {
            throw new ForbiddenOperationException("Members may only view their own loans.");
        }
        return loan;
    }

    public PageResponse<LoanResponse> search(String status, Integer memberId, Integer copyId, int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        List<LoanResponse> items = loanRepository.search(status, memberId, copyId, safeSize, safePage * safeSize);
        long total = loanRepository.count(status, memberId, copyId);
        return PageResponse.of(items, safePage, safeSize, total);
    }

    public PageResponse<LoanResponse> findMemberLoans(Integer memberId, Boolean activeOnly,
                                                      CustomUserDetails requester, int page, int size) {
        if (!SecurityUtils.isStaff(requester) && !requester.getAccountId().equals(memberId)) {
            throw new ForbiddenOperationException("Members may only view their own borrowing history.");
        }
        String status = Boolean.TRUE.equals(activeOnly) ? "ACTIVE" : null;
        return search(status, memberId, null, page, size);
    }

    public PageResponse<LoanResponse> findOverdue(int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        List<LoanResponse> items = loanRepository.findOverdueFromView(safeSize, safePage * safeSize);
        long total = loanRepository.countOverdueFromView();
        return PageResponse.of(items, safePage, safeSize, total);
    }
}
