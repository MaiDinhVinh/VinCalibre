package com.vincalibre.vincalibre.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.vincalibre.vincalibre.model.enums.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** The requests the Circulation page makes when a librarian fulfils a reservation. */
class ReservationCheckoutIntegrationTest extends AbstractMySqlIntegrationTest {

    @Autowired WebApplicationContext context;
    MockMvc mvc;

    @BeforeEach
    void setUpMvc() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    private String checkoutBody(int copy, int member) {
        return "{\"copyId\":" + copy + ",\"memberId\":" + member + "}";
    }

    @Test
    void reservedBookCanBeCheckedOutOnceACopyIsReturned() throws Exception {
        RequestPostProcessor librarian = user(principal(LIBRARIAN_ID, Role.LIBRARIAN));
        int book = createBook();
        int copy = createCopy(book);
        int waiting = createMember();
        String copies = "/api/books/" + book + "/copies";

        mvc.perform(post("/api/loans/checkout").with(librarian).contentType(MediaType.APPLICATION_JSON)
                .content(checkoutBody(copy, createMember()))).andExpect(status().isCreated());
        int loan = jdbc.queryForObject("SELECT loan_id FROM loan WHERE open_copy_id = ?", Integer.class, copy);
        mvc.perform(post("/api/reservations").with(librarian).contentType(MediaType.APPLICATION_JSON)
                .content("{\"bookId\":" + book + ",\"memberId\":" + waiting + "}")).andExpect(status().isCreated());

        // Every copy is out: the page must see that, and the server must refuse.
        mvc.perform(get(copies).with(librarian)).andExpect(jsonPath("$[0].availabilityStatus").value("ON_LOAN"));
        mvc.perform(post("/api/loans/checkout").with(librarian).contentType(MediaType.APPLICATION_JSON)
                .content(checkoutBody(copy, waiting))).andExpect(status().isConflict());

        // After the return the copy is offered, and checking it out fulfils the reservation.
        mvc.perform(post("/api/loans/" + loan + "/return").with(librarian)).andExpect(status().isOk());
        mvc.perform(get(copies).with(librarian)).andExpect(jsonPath("$[0].availabilityStatus").value("AVAILABLE"));
        mvc.perform(post("/api/loans/checkout").with(librarian).contentType(MediaType.APPLICATION_JSON)
                .content(checkoutBody(copy, waiting))).andExpect(status().isCreated());
        assertEquals("FULFILLED", jdbc.queryForObject(
                "SELECT status FROM reservation WHERE book_id = ? AND member_id = ?", String.class, book, waiting));
    }
}
