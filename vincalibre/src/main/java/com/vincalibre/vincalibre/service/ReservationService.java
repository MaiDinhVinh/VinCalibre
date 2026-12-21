package com.vincalibre.vincalibre.service;

import com.vincalibre.vincalibre.config.AuditContextHelper;
import com.vincalibre.vincalibre.dto.common.PageResponse;
import com.vincalibre.vincalibre.dto.reservation.ReservationRequest;
import com.vincalibre.vincalibre.dto.reservation.ReservationResponse;
import com.vincalibre.vincalibre.exception.BusinessRuleException;
import com.vincalibre.vincalibre.exception.DuplicateResourceException;
import com.vincalibre.vincalibre.exception.ForbiddenOperationException;
import com.vincalibre.vincalibre.exception.ResourceNotFoundException;
import com.vincalibre.vincalibre.model.Book;
import com.vincalibre.vincalibre.model.Reservation;
import com.vincalibre.vincalibre.model.UserAccount;
import com.vincalibre.vincalibre.model.enums.AccountStatus;
import com.vincalibre.vincalibre.model.enums.ReservationStatus;
import com.vincalibre.vincalibre.model.enums.Role;
import com.vincalibre.vincalibre.repository.BookCopyRepository;
import com.vincalibre.vincalibre.repository.BookRepository;
import com.vincalibre.vincalibre.repository.LoanRepository;
import com.vincalibre.vincalibre.repository.ReservationRepository;
import com.vincalibre.vincalibre.repository.UserAccountRepository;
import com.vincalibre.vincalibre.security.CustomUserDetails;
import com.vincalibre.vincalibre.security.SecurityUtils;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReservationService {

    private final ReservationRepository reservationRepository;
    private final BookRepository bookRepository;
    private final BookCopyRepository bookCopyRepository;
    private final UserAccountRepository userAccountRepository;
    private final LoanRepository loanRepository;
    private final AuditContextHelper auditContextHelper;

    public ReservationService(ReservationRepository reservationRepository,
                              BookRepository bookRepository,
                              BookCopyRepository bookCopyRepository,
                              UserAccountRepository userAccountRepository,
                              LoanRepository loanRepository,
                              AuditContextHelper auditContextHelper) {
        this.reservationRepository = reservationRepository;
        this.bookRepository = bookRepository;
        this.bookCopyRepository = bookCopyRepository;
        this.userAccountRepository = userAccountRepository;
        this.loanRepository = loanRepository;
        this.auditContextHelper = auditContextHelper;
    }

    @Transactional
    public ReservationResponse create(ReservationRequest request, CustomUserDetails requester) {
        Integer targetMemberId;
        if (SecurityUtils.isStaff(requester)) {
            if (request.memberId() == null) {
                throw new IllegalArgumentException("memberId is required when staff places a reservation.");
            }
            targetMemberId = request.memberId();
        } else {
            // Never trust user-supplied memberId for MEMBER role
            targetMemberId = requester.getAccountId();
        }

        UserAccount member = userAccountRepository.findById(targetMemberId)
                .orElseThrow(() -> new ResourceNotFoundException("Member not found: " + targetMemberId));
        if (member.getRole() != Role.MEMBER) {
            throw new BusinessRuleException("Reservations can only be placed for MEMBER accounts.");
        }
        if (member.getAccountStatus() != AccountStatus.ACTIVE) {
            throw new BusinessRuleException("Inactive or suspended members cannot place reservations.");
        }

        Book book = bookRepository.findEntityById(request.bookId())
                .orElseThrow(() -> new ResourceNotFoundException("Book not found: " + request.bookId()));
        if (!book.isActive()) {
            throw new BusinessRuleException("Cannot reserve an inactive book.");
        }

        if (reservationRepository.existsPendingByBookAndMember(request.bookId(), targetMemberId)) {
            throw new DuplicateResourceException("Member already has a pending reservation for this book.");
        }
        if (loanRepository.memberHasActiveLoanForBook(targetMemberId, request.bookId())) {
            throw new BusinessRuleException("Member already holds an active loan for this book.");
        }
        if (bookCopyRepository.countAvailableByBookId(request.bookId()) > 0) {
            throw new BusinessRuleException("Copies are currently available for checkout; reservation is not needed.");
        }

        Integer reservationId;
        auditContextHelper.setActor(requester.getAccountId());
        try {
            reservationId = reservationRepository.insertPending(request.bookId(), targetMemberId);
        } finally {
            auditContextHelper.clearActor();
        }

        return reservationRepository.findDetailById(reservationId)
                .orElseThrow(() -> new ResourceNotFoundException("Reservation not found: " + reservationId));
    }

    @Transactional
    public ReservationResponse cancel(Integer reservationId, CustomUserDetails requester) {
        Reservation reservation = reservationRepository.findEntityById(reservationId)
                .orElseThrow(() -> new ResourceNotFoundException("Reservation not found: " + reservationId));

        if (!SecurityUtils.isStaff(requester) && !requester.getAccountId().equals(reservation.getMemberId())) {
            throw new ForbiddenOperationException("Members may only cancel their own reservations.");
        }
        if (reservation.getStatus() != ReservationStatus.PENDING) {
            throw new BusinessRuleException("Only pending reservations can be cancelled.");
        }

        auditContextHelper.setActor(requester.getAccountId());
        try {
            int updated = reservationRepository.cancelPending(reservationId);
            if (updated == 0) {
                throw new BusinessRuleException("Reservation could not be cancelled.");
            }
        } finally {
            auditContextHelper.clearActor();
        }

        return reservationRepository.findDetailById(reservationId)
                .orElseThrow(() -> new ResourceNotFoundException("Reservation not found: " + reservationId));
    }

    public PageResponse<ReservationResponse> search(Integer bookId, Integer memberId,
                                                    ReservationStatus status, int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        List<ReservationResponse> items = reservationRepository.search(bookId, memberId, status, safeSize, safePage * safeSize);
        long total = reservationRepository.count(bookId, memberId, status);
        return PageResponse.of(items, safePage, safeSize, total);
    }

    public PageResponse<ReservationResponse> findForMember(Integer memberId, ReservationStatus status,
                                                           int page, int size) {
        return search(null, memberId, status, page, size);
    }

    public List<ReservationResponse> findQueueForBook(Integer bookId) {
        bookRepository.findEntityById(bookId)
                .orElseThrow(() -> new ResourceNotFoundException("Book not found: " + bookId));
        return reservationRepository.search(bookId, null, ReservationStatus.PENDING, 200, 0);
    }
}
