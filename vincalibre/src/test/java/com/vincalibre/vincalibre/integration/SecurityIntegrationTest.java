package com.vincalibre.vincalibre.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.vincalibre.vincalibre.model.enums.AccountStatus;
import com.vincalibre.vincalibre.model.enums.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

class SecurityIntegrationTest extends AbstractMySqlIntegrationTest {

    @Autowired WebApplicationContext context;
    MockMvc mvc;

    @BeforeEach
    void setUpMvc() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    private MockHttpSession login(int accountId) throws Exception {
        String body = "{\"email\":\"" + emailOf(accountId) + "\",\"password\":\"Secret#123\"}";
        return (MockHttpSession) mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andReturn().getRequest().getSession(false);
    }

    @Test
    void anonymousRequestsGet401() throws Exception {
        mvc.perform(get("/api/books")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/users")).andExpect(status().isUnauthorized());
    }

    @Test
    void wrongPasswordGets401AndSeedAccountCanLogIn() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"member@vincalibre.test\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized());
        String response = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"member@vincalibre.test\",\"password\":\"VinCalibre@2026\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertTrue(!response.contains("password"), "password hash must never be exposed");
    }

    @Test
    void inactiveAccountCannotLogIn() throws Exception {
        int inactive = createUser(Role.MEMBER, AccountStatus.INACTIVE);
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + emailOf(inactive) + "\",\"password\":\"Secret#123\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void roleRestrictionsAreEnforced() throws Exception {
        MockHttpSession member = login(createMember());
        MockHttpSession librarian = login(createUser(Role.LIBRARIAN, AccountStatus.ACTIVE));
        MockHttpSession admin = login(createUser(Role.ADMIN, AccountStatus.ACTIVE));

        mvc.perform(get("/api/books").session(member)).andExpect(status().isOk());
        mvc.perform(get("/api/members").session(member)).andExpect(status().isForbidden());
        mvc.perform(get("/api/reports/summary").session(member)).andExpect(status().isForbidden());
        mvc.perform(post("/api/loans/checkout").session(member).contentType(MediaType.APPLICATION_JSON)
                .content("{\"copyId\":1,\"memberId\":6}")).andExpect(status().isForbidden());

        mvc.perform(get("/api/members").session(librarian)).andExpect(status().isOk());
        mvc.perform(get("/api/reports/summary").session(librarian)).andExpect(status().isOk());
        mvc.perform(get("/api/admin/users").session(librarian)).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/audit-logs").session(librarian)).andExpect(status().isForbidden());

        mvc.perform(get("/api/admin/users").session(admin)).andExpect(status().isOk());
        mvc.perform(get("/api/admin/audit-logs").session(admin)).andExpect(status().isOk());
    }

    @Test
    void memberCannotReadAnotherMembersData() throws Exception {
        int me = createMember();
        int other = createMember();
        MockHttpSession session = login(me);
        mvc.perform(get("/api/members/" + me).session(session)).andExpect(status().isOk());
        mvc.perform(get("/api/members/" + other).session(session)).andExpect(status().isForbidden());
        mvc.perform(get("/api/members/" + other + "/loans").session(session)).andExpect(status().isForbidden());
    }

    @Test
    void logoutInvalidatesSession() throws Exception {
        MockHttpSession session = login(createMember());
        mvc.perform(post("/api/auth/logout").session(session)).andExpect(status().isNoContent());
        assertEquals(401, mvc.perform(get("/api/books").session(session)).andReturn().getResponse().getStatus());
    }
}
