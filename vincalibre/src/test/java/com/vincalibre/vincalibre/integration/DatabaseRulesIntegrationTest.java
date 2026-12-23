package com.vincalibre.vincalibre.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vincalibre.vincalibre.dto.member.MemberCreateRequest;
import com.vincalibre.vincalibre.dto.member.MemberUpdateRequest;
import com.vincalibre.vincalibre.model.enums.AccountStatus;
import com.vincalibre.vincalibre.model.enums.Role;
import com.vincalibre.vincalibre.repository.MemberPhoneRepository;
import com.vincalibre.vincalibre.service.MemberService;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/** Rules enforced by MySQL itself: phone encryption and the validation triggers. */
class DatabaseRulesIntegrationTest extends AbstractMySqlIntegrationTest {

    @Autowired MemberService memberService;
    @Autowired NamedParameterJdbcTemplate namedJdbc;

    private int register(String phone) {
        String email = "p" + UUID.randomUUID().toString().substring(0, 8) + "@test.local";
        return memberService.register(new MemberCreateRequest("Phone Test", email, "Secret#123", phone), LIBRARIAN_ID)
                .accountId();
    }

    private byte[] stored(int id) {
        return jdbc.queryForObject("SELECT phone_encrypted FROM user_account WHERE account_id = ?", byte[].class, id);
    }

    private String phoneOf(int id) {
        return memberService.findById(id, principal(id, Role.MEMBER)).phone();
    }

    private void insertLoan(int copy, int member) {
        jdbc.update("INSERT INTO loan (copy_id, member_id, issued_by, due_date) VALUES (?, ?, ?, CURRENT_DATE + INTERVAL 14 DAY)",
                copy, member, LIBRARIAN_ID);
    }

    private void assertRejected(String code, Runnable action) {
        DataAccessException e = assertThrows(DataAccessException.class, action::run);
        assertEquals(code, e.getMostSpecificCause().getMessage());
    }

    @Test
    void phoneIsEncryptedAtRestAndReadableThroughTheApp() {
        int a = register("+84 912 345 678");
        int b = register("+84 912 345 678");
        assertEquals("+84 912 345 678", phoneOf(a));
        assertFalse(new String(stored(a), StandardCharsets.ISO_8859_1).contains("912"));
        assertFalse(java.util.Arrays.equals(stored(a), stored(b)), "same number must not give the same bytes");
        assertEquals(32, stored(a).length); // 16-byte IV + one AES block
    }

    @Test
    void wrongOrMissingKeyRevealsNothing() {
        int id = register("0912345678");
        assertFalse(new MemberPhoneRepository(namedJdbc, "another-key").find(id).orElse("").contains("0912345678"));
        assertTrue(new MemberPhoneRepository(namedJdbc, "").find(id).isEmpty());
    }

    @Test
    void updateKeepsChangesOrClearsPhone() {
        int id = register("0912345678");
        String email = emailOf(id);
        memberService.update(id, new MemberUpdateRequest("Renamed", email, null));
        assertEquals("0912345678", phoneOf(id));
        memberService.update(id, new MemberUpdateRequest("Renamed", email, "0987654321"));
        assertEquals("0987654321", phoneOf(id));
        memberService.update(id, new MemberUpdateRequest("Renamed", email, ""));
        assertNull(phoneOf(id));
        assertNull(stored(id));
    }

    @Test
    void loanTriggerRejectsDirectInsertsThatBreakRules() {
        assertRejected("MEMBER_NOT_ACTIVE",
                () -> insertLoan(createCopy(createBook()), createUser(Role.MEMBER, AccountStatus.SUSPENDED)));
        assertRejected("ACCOUNT_NOT_A_MEMBER", () -> insertLoan(createCopy(createBook()), LIBRARIAN_ID));

        int lost = createCopy(createBook());
        jdbc.update("UPDATE book_copy SET copy_status = 'LOST' WHERE copy_id = ?", lost);
        assertRejected("COPY_NOT_IN_SERVICE", () -> insertLoan(lost, createMember()));

        int member = createMember();
        for (int i = 0; i < 5; i++) {
            insertLoan(createCopy(createBook()), member);
        }
        assertRejected("MAX_ACTIVE_LOANS_REACHED", () -> insertLoan(createCopy(createBook()), member));
    }

    @Test
    void reservationTriggerRejectsDirectInsertsThatBreakRules() {
        String sql = "INSERT INTO reservation (book_id, member_id) VALUES (?, ?)";
        int suspended = createUser(Role.MEMBER, AccountStatus.SUSPENDED);
        assertRejected("MEMBER_NOT_ACTIVE", () -> jdbc.update(sql, createBook(), suspended));
        assertRejected("ACCOUNT_NOT_A_MEMBER", () -> jdbc.update(sql, createBook(), LIBRARIAN_ID));
        int inactive = createBook();
        jdbc.update("UPDATE book SET is_active = FALSE WHERE book_id = ?", inactive);
        assertRejected("BOOK_INACTIVE", () -> jdbc.update(sql, inactive, createMember()));
        assertEquals(1, jdbc.update(sql, createBook(), createMember()));
    }
}
