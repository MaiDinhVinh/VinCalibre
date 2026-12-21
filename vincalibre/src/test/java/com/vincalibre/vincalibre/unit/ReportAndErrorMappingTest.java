package com.vincalibre.vincalibre.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vincalibre.vincalibre.dto.report.PopularBookResponse;
import com.vincalibre.vincalibre.exception.GlobalExceptionHandler;
import com.vincalibre.vincalibre.repository.ReportRepository;
import com.vincalibre.vincalibre.service.ReportService;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class ReportAndErrorMappingTest {

    @Test
    void csvEscapesCommasAndQuotes() {
        ReportRepository repo = Mockito.mock(ReportRepository.class);
        Mockito.when(repo.getPopularBooks(null, null, 5)).thenReturn(List.of(
                new PopularBookResponse(1, 3, "Hello, \"World\"", null, "Databases", 12, 2)));
        String csv = new ReportService(repo).exportCsv("popular-books", null, null, null, 5);
        String[] lines = csv.split("\n");
        assertEquals("rank,book_id,title,isbn,category,total_loans,available_copies", lines[0]);
        assertEquals("1,3,\"Hello, \"\"World\"\"\",,Databases,12,2", lines[1]);
    }

    @Test
    void invertedDateRangeIsRejected() {
        ReportService service = new ReportService(Mockito.mock(ReportRepository.class));
        assertThrows(IllegalArgumentException.class,
                () -> service.getPopularBooks(LocalDate.of(2026, 2, 1), LocalDate.of(2026, 1, 1), 5));
    }

    @Test
    void unknownReportTypeIsRejected() {
        ReportService service = new ReportService(Mockito.mock(ReportRepository.class));
        assertThrows(IllegalArgumentException.class, () -> service.exportCsv("nope", null, null, null, 5));
    }

    @Test
    void procedureSignalsMapToFriendlyMessages() {
        assertTrue(GlobalExceptionHandler.mapProcedureSignal("MAX_ACTIVE_LOANS_REACHED").contains("5"));
        assertTrue(GlobalExceptionHandler.mapProcedureSignal("COPY_ALREADY_ON_LOAN").contains("already"));
        // Unknown text must never be echoed back to the client.
        assertEquals("Operation violates library circulation rules.",
                GlobalExceptionHandler.mapProcedureSignal("SELECT secret FROM x"));
    }
}
