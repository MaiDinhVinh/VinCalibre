package com.vincalibre.vincalibre.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.vincalibre.vincalibre.config.AuditContextHelper;
import com.vincalibre.vincalibre.exception.BusinessRuleException;
import com.vincalibre.vincalibre.exception.ForbiddenOperationException;
import com.vincalibre.vincalibre.model.Loan;
import com.vincalibre.vincalibre.model.UserAccount;
import com.vincalibre.vincalibre.model.enums.AccountStatus;
import com.vincalibre.vincalibre.model.enums.Role;
import com.vincalibre.vincalibre.repository.LoanRepository;
import com.vincalibre.vincalibre.repository.ReservationRepository;
import com.vincalibre.vincalibre.security.CustomUserDetails;
import com.vincalibre.vincalibre.service.LoanService;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** Unit tests of the renewal business rules (no database needed). */
class LoanServiceRenewalTest {

    private LoanRepository loanRepository;
    private ReservationRepository reservationRepository;
    private AuditContextHelper auditContextHelper;
    private LoanService service;

    @BeforeEach
    void setUp() {
        loanRepository = Mockito.mock(LoanRepository.class);
        reservationRepository = Mockito.mock(ReservationRepository.class);
        auditContextHelper = Mockito.mock(AuditContextHelper.class);
        service = new LoanService(loanRepository, reservationRepository, auditContextHelper);
    }

    private static CustomUserDetails user(int id, Role role) {
        return new CustomUserDetails(new UserAccount(id, "User " + id, "u" + id + "@x.test",
                "h", role, AccountStatus.ACTIVE, LocalDate.now()));
    }

    private static Loan loan(LocalDate due, short renewals, LocalDateTime returned) {
        return new Loan(10, 5, 7, 2, LocalDateTime.now().minusDays(3), due, returned, renewals);
    }

    @Test
    void renewExtendsDueDateByFourteenDaysFromCurrentDueDate() {
        LocalDate due = LocalDate.now().plusDays(3);
        when(loanRepository.findEntityByIdForUpdate(10)).thenReturn(Optional.of(loan(due, (short) 0, null)));
        when(loanRepository.findBookIdByCopyId(5)).thenReturn(1);
        when(reservationRepository.existsPendingForBookByOtherMember(1, 7)).thenReturn(false);
        when(loanRepository.renewLoan(Mockito.eq(10), any())).thenReturn(1);
        when(loanRepository.findDetailById(10)).thenReturn(Optional.empty());

        assertThrows(RuntimeException.class, () -> service.renewLoan(10, user(7, Role.MEMBER)));
        verify(loanRepository).renewLoan(10, due.plusDays(14));
        verify(auditContextHelper).clearActor();
    }

    @Test
    void secondRenewalIsRejected() {
        when(loanRepository.findEntityByIdForUpdate(10))
                .thenReturn(Optional.of(loan(LocalDate.now().plusDays(3), (short) 1, null)));
        assertThrows(BusinessRuleException.class, () -> service.renewLoan(10, user(7, Role.MEMBER)));
        verify(loanRepository, never()).renewLoan(anyInt(), any());
    }

    @Test
    void overdueLoanCannotBeRenewed() {
        when(loanRepository.findEntityByIdForUpdate(10))
                .thenReturn(Optional.of(loan(LocalDate.now().minusDays(1), (short) 0, null)));
        assertThrows(BusinessRuleException.class, () -> service.renewLoan(10, user(7, Role.MEMBER)));
    }

    @Test
    void pendingReservationByAnotherMemberBlocksRenewal() {
        when(loanRepository.findEntityByIdForUpdate(10))
                .thenReturn(Optional.of(loan(LocalDate.now().plusDays(3), (short) 0, null)));
        when(loanRepository.findBookIdByCopyId(5)).thenReturn(1);
        when(reservationRepository.existsPendingForBookByOtherMember(1, 7)).thenReturn(true);
        assertThrows(BusinessRuleException.class, () -> service.renewLoan(10, user(7, Role.MEMBER)));
        verify(loanRepository, never()).renewLoan(anyInt(), any());
    }

    @Test
    void returnedLoanCannotBeRenewed() {
        when(loanRepository.findEntityByIdForUpdate(10))
                .thenReturn(Optional.of(loan(LocalDate.now().plusDays(3), (short) 0, LocalDateTime.now())));
        assertThrows(BusinessRuleException.class, () -> service.renewLoan(10, user(7, Role.LIBRARIAN)));
    }

    @Test
    void memberCannotRenewSomeoneElsesLoan() {
        when(loanRepository.findEntityByIdForUpdate(10))
                .thenReturn(Optional.of(loan(LocalDate.now().plusDays(3), (short) 0, null)));
        assertThrows(ForbiddenOperationException.class, () -> service.renewLoan(10, user(99, Role.MEMBER)));
    }

    @Test
    void memberCannotViewSomeoneElsesLoan() {
        com.vincalibre.vincalibre.dto.loan.LoanResponse resp = new com.vincalibre.vincalibre.dto.loan.LoanResponse(
                10, 5, "C", 1, "T", 7, "M", "m@x.test", 2, "S", LocalDateTime.now(),
                LocalDate.now(), null, (short) 0, false, 0);
        when(loanRepository.findDetailById(10)).thenReturn(Optional.of(resp));
        assertThrows(ForbiddenOperationException.class, () -> service.findById(10, user(99, Role.MEMBER)));
        assertEquals(10, service.findById(10, user(7, Role.MEMBER)).loanId());
    }
}
