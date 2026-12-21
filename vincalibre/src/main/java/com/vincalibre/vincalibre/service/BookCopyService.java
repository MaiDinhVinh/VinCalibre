package com.vincalibre.vincalibre.service;

import com.vincalibre.vincalibre.config.AuditContextHelper;
import com.vincalibre.vincalibre.dto.common.PageResponse;
import com.vincalibre.vincalibre.dto.copy.BookCopyRequest;
import com.vincalibre.vincalibre.dto.copy.BookCopyResponse;
import com.vincalibre.vincalibre.dto.copy.BookCopyUpdateRequest;
import com.vincalibre.vincalibre.exception.BusinessRuleException;
import com.vincalibre.vincalibre.exception.DuplicateResourceException;
import com.vincalibre.vincalibre.exception.ResourceNotFoundException;
import com.vincalibre.vincalibre.model.BookCopy;
import com.vincalibre.vincalibre.model.enums.CopyStatus;
import com.vincalibre.vincalibre.repository.BookCopyRepository;
import com.vincalibre.vincalibre.repository.BookRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BookCopyService {

    private final BookCopyRepository bookCopyRepository;
    private final BookRepository bookRepository;
    private final AuditContextHelper auditContextHelper;

    public BookCopyService(BookCopyRepository bookCopyRepository,
                           BookRepository bookRepository,
                           AuditContextHelper auditContextHelper) {
        this.bookCopyRepository = bookCopyRepository;
        this.bookRepository = bookRepository;
        this.auditContextHelper = auditContextHelper;
    }

    public PageResponse<BookCopyResponse> search(Integer bookId, String inventoryCode, CopyStatus status,
                                                 Boolean availableOnly, int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        List<BookCopyResponse> items = bookCopyRepository.search(
                bookId, inventoryCode, status, availableOnly, safeSize, safePage * safeSize);
        long total = bookCopyRepository.count(bookId, inventoryCode, status, availableOnly);
        return PageResponse.of(items, safePage, safeSize, total);
    }

    public List<BookCopyResponse> findByBookId(Integer bookId) {
        bookRepository.findEntityById(bookId)
                .orElseThrow(() -> new ResourceNotFoundException("Book not found: " + bookId));
        return bookCopyRepository.findByBookId(bookId);
    }

    public BookCopyResponse findById(Integer copyId) {
        return bookCopyRepository.findDetailById(copyId)
                .orElseThrow(() -> new ResourceNotFoundException("Physical copy not found: " + copyId));
    }

    @Transactional
    public BookCopyResponse create(BookCopyRequest request) {
        bookRepository.findEntityById(request.bookId())
                .orElseThrow(() -> new ResourceNotFoundException("Book not found: " + request.bookId()));

        String code = request.inventoryCode().trim();
        if (bookCopyRepository.existsByInventoryCode(code)) {
            throw new DuplicateResourceException("Inventory code '" + code + "' already exists.");
        }
        String shelf = request.shelfLocation() != null && !request.shelfLocation().isBlank()
                ? request.shelfLocation().trim() : null;

        BookCopy copy = new BookCopy(null, request.bookId(), code, shelf, CopyStatus.IN_SERVICE);
        Integer copyId = bookCopyRepository.insert(copy);
        return findById(copyId);
    }

    @Transactional
    public BookCopyResponse updateDetails(Integer copyId, BookCopyUpdateRequest request) {
        bookCopyRepository.findDetailById(copyId)
                .orElseThrow(() -> new ResourceNotFoundException("Physical copy not found: " + copyId));

        String code = request.inventoryCode().trim();
        if (bookCopyRepository.existsByInventoryCodeAndIdNot(code, copyId)) {
            throw new DuplicateResourceException("Inventory code '" + code + "' already exists.");
        }
        String shelf = request.shelfLocation() != null && !request.shelfLocation().isBlank()
                ? request.shelfLocation().trim() : null;

        bookCopyRepository.updateDetails(copyId, code, shelf);
        return findById(copyId);
    }

    @Transactional
    public BookCopyResponse updateStatus(Integer copyId, CopyStatus newStatus, Integer actorId) {
        BookCopyResponse existing = bookCopyRepository.findDetailById(copyId)
                .orElseThrow(() -> new ResourceNotFoundException("Physical copy not found: " + copyId));

        if (existing.copyStatus() == newStatus) {
            return existing;
        }
        if (newStatus == CopyStatus.WITHDRAWN && bookCopyRepository.hasActiveLoan(copyId)) {
            throw new BusinessRuleException("Cannot withdraw a physical copy while it has an active loan.");
        }

        // Bind @app_user_id so trg_book_copy_after_update attributes the STATUS_CHANGE audit entry
        auditContextHelper.setActor(actorId);
        try {
            bookCopyRepository.updateStatus(copyId, newStatus);
        } finally {
            auditContextHelper.clearActor();
        }
        return findById(copyId);
    }
}
