package com.vincalibre.vincalibre.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vincalibre.vincalibre.dto.loan.CheckoutRequest;
import com.vincalibre.vincalibre.dto.loan.LoanResponse;
import com.vincalibre.vincalibre.dto.loan.ReturnResponse;
import com.vincalibre.vincalibre.dto.reservation.ReservationRequest;
import com.vincalibre.vincalibre.dto.reservation.ReservationResponse;
import com.vincalibre.vincalibre.exception.BusinessRuleException;
import com.vincalibre.vincalibre.exception.DuplicateResourceException;
import com.vincalibre.vincalibre.model.enums.AccountStatus;
import com.vincalibre.vincalibre.model.enums.ReservationStatus;
import com.vincalibre.vincalibre.model.enums.Role;
import com.vincalibre.vincalibre.service.LoanService;
import com.vincalibre.vincalibre.service.ReservationService;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;

class CirculationIntegrationTest extends AbstractMySqlIntegrationTest {

    @Autowired LoanService loanService;
    @Autowired ReservationService reservationService;

    private LoanResponse checkout(int copyId, int memberId) {
        return loanService.checkout(new CheckoutRequest(copyId, memberId), LIBRARIAN_ID);
    }

    private static void assertSignal(String code, Runnable action) {
        DataAccessException ex = assertThrows(DataAccessException.class, action::run);
        assertTrue(ex.getMostSpecificCause().getMessage().contains(code),
                "expected " + code + " but was " + ex.getMostSpecificCause().getMessage());
    }

    @Test
    void successfulCheckoutCreatesFourteenDayLoanAndAuditRow() {
        int member = createMember();
        int copy = createCopy(createBook());
        LoanResponse loan = checkout(copy, member);
        assertEquals(loan.checkoutDate().toLocalDate().plusDays(14), loan.dueDate());
        Integer audits = jdbc.queryForObject(
                "SELECT COUNT(*) FROM audit_log WHERE entity_name='loan' AND record_id=? AND action='CHECKOUT' AND actor_id=?",
                Integer.class, loan.loanId(), LIBRARIAN_ID);
        assertEquals(1, audits, "trigger must write exactly one CHECKOUT audit row");
    }

    @Test
    void sixthActiveLoanIsRejectedAndNothingIsInserted() {
        int member = createMember();
        int book = createBook();
        for (int i = 0; i < 5; i++) {
            checkout(createCopy(book), member);
        }
        int extraCopy = createCopy(book);
        assertSignal("MAX_ACTIVE_LOANS_REACHED", () -> checkout(extraCopy, member));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM loan WHERE copy_id=?", Integer.class, extraCopy));
    }

    @Test
    void suspendedMemberCannotBorrow() {
        int member = createUser(Role.MEMBER, AccountStatus.SUSPENDED);
        int copy = createCopy(createBook());
        assertSignal("MEMBER_NOT_ACTIVE", () -> checkout(copy, member));
    }

    @Test
    void memberWithOverdueLoanCannotBorrow() {
        int member = createMember();
        int oldCopy = createCopy(createBook());
        jdbc.update("INSERT INTO loan (copy_id, member_id, issued_by, checkout_date, due_date) "
                + "VALUES (?, ?, ?, '2026-01-01 10:00:00', '2026-01-15')", oldCopy, member, LIBRARIAN_ID);
        int newCopy = createCopy(createBook());
        assertSignal("MEMBER_HAS_OVERDUE_LOANS", () -> checkout(newCopy, member));
    }

    @Test
    void copyCannotHaveTwoActiveLoans() {
        int copy = createCopy(createBook());
        checkout(copy, createMember());
        assertSignal("COPY_ALREADY_ON_LOAN", () -> checkout(copy, createMember()));
    }

    @Test
    void returnClosesLoanAndAllowsCheckoutAgain() {
        int copy = createCopy(createBook());
        LoanResponse loan = checkout(copy, createMember());
        ReturnResponse returned = loanService.returnLoan(loan.loanId(), LIBRARIAN_ID);
        assertNotNull(returned.loan().returnDate());
        assertFalse(returned.hasPendingReservation());
        assertSignal("LOAN_ALREADY_RETURNED", () -> loanService.returnLoan(loan.loanId(), LIBRARIAN_ID));
        checkout(copy, createMember());
    }

    @Test
    void renewalAddsFourteenDaysOnceOnly() {
        int member = createMember();
        LoanResponse loan = checkout(createCopy(createBook()), member);
        LoanResponse renewed = loanService.renewLoan(loan.loanId(), principal(member, Role.MEMBER));
        assertEquals(loan.dueDate().plusDays(14), renewed.dueDate());
        assertEquals(1, renewed.renewalCount());
        assertThrows(BusinessRuleException.class,
                () -> loanService.renewLoan(loan.loanId(), principal(member, Role.MEMBER)));
    }

    @Test
    void reservationQueueHasPriorityAndDuplicatesAreRejected() {
        int book = createBook();
        int copy = createCopy(book);
        int holder = createMember();
        int waiting = createMember();
        int outsider = createMember();
        LoanResponse loan = checkout(copy, holder);

        ReservationResponse reservation = reservationService.create(
                new ReservationRequest(book, null), principal(waiting, Role.MEMBER));
        assertEquals(ReservationStatus.PENDING, reservation.status());
        assertEquals(1, reservation.queuePosition());
        assertThrows(DuplicateResourceException.class, () -> reservationService.create(
                new ReservationRequest(book, null), principal(waiting, Role.MEMBER)));

        // Holder cannot renew while someone is waiting.
        assertThrows(BusinessRuleException.class,
                () -> loanService.renewLoan(loan.loanId(), principal(holder, Role.MEMBER)));

        ReturnResponse returned = loanService.returnLoan(loan.loanId(), LIBRARIAN_ID);
        assertTrue(returned.hasPendingReservation());
        assertEquals(waiting, returned.nextReservedMemberId());

        assertSignal("RESERVED_FOR_ANOTHER_MEMBER", () -> checkout(copy, outsider));
        checkout(copy, waiting);
        assertEquals("FULFILLED", jdbc.queryForObject(
                "SELECT status FROM reservation WHERE reservation_id=?", String.class, reservation.reservationId()));
    }

    @Test
    void cancelledReservationsDoNotBlockAndOnlyOwnerMayCancel() {
        int book = createBook();
        int copy = createCopy(book);
        checkout(copy, createMember());
        int waiting = createMember();
        ReservationResponse r = reservationService.create(new ReservationRequest(book, null), principal(waiting, Role.MEMBER));
        assertThrows(com.vincalibre.vincalibre.exception.ForbiddenOperationException.class,
                () -> reservationService.cancel(r.reservationId(), principal(createMember(), Role.MEMBER)));
        assertEquals(ReservationStatus.CANCELLED,
                reservationService.cancel(r.reservationId(), principal(waiting, Role.MEMBER)).status());
    }

    @Test
    void concurrentCheckoutsOfSameCopyIssueItOnlyOnce() throws Exception {
        int copy = createCopy(createBook());
        int threads = 6;
        List<Integer> members = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            members.add(createMember());
        }
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        for (int member : members) {
            Callable<Boolean> task = () -> {
                start.await();
                try {
                    checkout(copy, member);
                    return true;
                } catch (RuntimeException e) {
                    return false;
                }
            };
            results.add(pool.submit(task));
        }
        start.countDown();
        int successes = 0;
        for (Future<Boolean> f : results) {
            if (f.get()) {
                successes++;
            }
        }
        pool.shutdown();
        assertEquals(1, successes);
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM loan WHERE copy_id=? AND return_date IS NULL", Integer.class, copy));
    }
}
