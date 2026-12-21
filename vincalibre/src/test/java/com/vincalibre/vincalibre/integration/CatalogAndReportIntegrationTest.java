package com.vincalibre.vincalibre.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vincalibre.vincalibre.dto.catalog.AuthorRequest;
import com.vincalibre.vincalibre.dto.catalog.BookDetailResponse;
import com.vincalibre.vincalibre.dto.catalog.BookRequest;
import com.vincalibre.vincalibre.dto.catalog.CategoryRequest;
import com.vincalibre.vincalibre.dto.common.PageResponse;
import com.vincalibre.vincalibre.dto.copy.BookCopyRequest;
import com.vincalibre.vincalibre.exception.BusinessRuleException;
import com.vincalibre.vincalibre.exception.DuplicateResourceException;
import com.vincalibre.vincalibre.model.enums.CopyStatus;
import com.vincalibre.vincalibre.service.AuthorService;
import com.vincalibre.vincalibre.service.BookCopyService;
import com.vincalibre.vincalibre.service.BookService;
import com.vincalibre.vincalibre.service.CategoryService;
import com.vincalibre.vincalibre.service.ReportService;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class CatalogAndReportIntegrationTest extends AbstractMySqlIntegrationTest {

    @Autowired BookService bookService;
    @Autowired AuthorService authorService;
    @Autowired CategoryService categoryService;
    @Autowired BookCopyService bookCopyService;
    @Autowired ReportService reportService;

    @Test
    void databaseIsReachableAndSeeded() {
        assertEquals(1, jdbc.queryForObject("SELECT 1", Integer.class));
        assertTrue(jdbc.queryForObject("SELECT COUNT(*) FROM book", Integer.class) >= 115);
        assertEquals(2, jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.views WHERE table_schema = DATABASE() "
                        + "AND table_name IN ('v_catalog_availability','v_overdue_loans')", Integer.class));
    }

    @Test
    void bookCrudSearchAndAvailability() {
        int authorId = authorService.create(new AuthorRequest("Zed Tester " + UUID.randomUUID())).authorId();
        int categoryId = categoryService.create(new CategoryRequest("Cat " + UUID.randomUUID(), null)).categoryId();
        String isbn = "978-1-23456-" + (100 + (int) (Math.random() * 899)) + "-0";
        String title = "Unique Title " + UUID.randomUUID();
        BookDetailResponse created = bookService.create(new BookRequest(isbn, title, (short) 2020, categoryId, true, List.of(authorId)));
        assertEquals(0, created.availableCopies());

        assertThrows(DuplicateResourceException.class,
                () -> bookService.create(new BookRequest(isbn, "Other", (short) 2021, categoryId, true, List.of(authorId))));

        bookCopyService.create(new BookCopyRequest(created.bookId(), "INV-" + UUID.randomUUID().toString().substring(0, 8), "Z1"));
        PageResponse<BookDetailResponse> byTitle = bookService.search(title, null, true, false, "title", "asc", 0, 10);
        assertEquals(1, byTitle.totalElements());
        assertEquals(1, byTitle.content().get(0).availableCopies());
        assertEquals(1, bookService.search(null, categoryId, null, false, "title", "asc", 0, 10).totalElements());

        // Referenced records cannot be deleted; category in use is protected.
        assertThrows(BusinessRuleException.class, () -> bookService.delete(created.bookId()));
        assertThrows(BusinessRuleException.class, () -> categoryService.delete(categoryId));
        assertThrows(BusinessRuleException.class, () -> authorService.delete(authorId));
    }

    @Test
    void copyStatusChangeIsAuditedWithActor() {
        int copy = createCopy(createBook());
        bookCopyService.updateStatus(copy, CopyStatus.LOST, LIBRARIAN_ID);
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM audit_log WHERE entity_name='book_copy' AND record_id=? AND action='STATUS_CHANGE' AND actor_id=?",
                Integer.class, copy, LIBRARIAN_ID));
        assertTrue(jdbc.queryForObject("SELECT @app_user_id IS NULL", Boolean.class) != null);
    }

    @Test
    void reportsRunAgainstSeedData() {
        var summary = reportService.getDashboardSummary();
        assertTrue(summary.totalCopies() >= 298);
        assertFalse(reportService.getPopularBooks(null, null, 5).isEmpty());
        assertFalse(reportService.getBorrowingStats("MONTHLY", null, null).isEmpty());
        assertFalse(reportService.getBorrowingStats("DAILY", null, null).isEmpty());
        assertFalse(reportService.getBorrowingStats("ANNUAL", null, null).isEmpty());
        assertTrue(reportService.getReservationStats(null, null, 5).totalReservations() > 0);
        assertTrue(reportService.exportCsv("borrowing-stats", "MONTHLY", null, null, 10).startsWith("period,"));
    }
}
