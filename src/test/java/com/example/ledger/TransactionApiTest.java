package com.example.ledger;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.ledger.config.LogSanitizer;
import com.example.ledger.exception.RequestValidationException;
import com.example.ledger.service.TransactionService;
import com.example.ledger.service.ValidationService;
import com.example.ledger.web.dto.CreateTransactionRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:ledger;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.flyway.locations=classpath:db/migration",
        "ledger.jwt.secret=test-secret-test-secret-test-secret-0123"
})
@AutoConfigureMockMvc
class TransactionApiTest {

    private static final String PW = "1234512345";
    private static final String SA_IBAN = "SA0380000000608010167519";
    private static final String AE_IBAN = "AE070331234567890123456";
    private static final String JO_IBAN = "JO94CBJO0010000000000131000302";
    private static final String KW_IBAN = "KW81CBKU0000000000001234560101";
    private static final String QA_IBAN = "QA58DOHB00001234567890ABCDEFG";
    private static final String BH_IBAN = "BH67BMAG00001299123456";
    private static final String SA_IBAN_BAD_CHECKSUM = "SA0380000000608010167518";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired ValidationService validation;
    @Autowired TransactionService transactions;

    String alice;
    String bob;
    String aliceToken;
    String bobToken;

    @BeforeEach
    void users() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        alice = "alice" + suffix;
        bob = "bob" + suffix;
        register(alice).andExpect(status().isCreated());
        register(bob).andExpect(status().isCreated());
        aliceToken = login(alice, PW);
        bobToken = login(bob, PW);
    }

    ResultActions register(String name) throws Exception {
        return mvc.perform(post("/api/v1/users").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("username", name, "password", PW))));
    }

    ResultActions loginRequest(String name, String password) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("username", name, "password", password))));
    }

    String login(String name, String password) throws Exception {
        String body = loginRequest(name, password).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("data").get("accessToken").asText();
    }

    static String bearer(String token) {
        return "Bearer " + token;
    }

    ResultActions createTx(String token, Object amount, String currency, String iban, String idemKey) throws Exception {
        var req = post("/api/v1/transactions").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("amount", amount, "currency", currency,
                        "description", "test", "counterpartyIban", iban)));
        if (idemKey != null) {
            req.header("Idempotency-Key", idemKey);
        }
        return mvc.perform(req);
    }

    ResultActions list(String token, String... params) throws Exception {
        var req = get("/api/v1/transactions").header("Authorization", bearer(token));
        for (int i = 0; i < params.length; i += 2) {
            req.param(params[i], params[i + 1]);
        }
        return mvc.perform(req);
    }

    @Test
    void loginReturnsBearerToken() throws Exception {
        loginRequest(alice, PW)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tokenType", is("Bearer")))
                .andExpect(jsonPath("$.data.accessToken", Matchers.not(Matchers.emptyString())))
                .andExpect(jsonPath("$.data.expiresIn", Matchers.greaterThan(3500)));
    }

    @Test
    void loginRejectsWrongPasswordAndUnknownUserTheSameWay() throws Exception {
        loginRequest(alice, "wrong-password-x").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message", is("Invalid username or password")));
        loginRequest("nobody-" + UUID.randomUUID(), PW).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message", is("Invalid username or password")));
        loginRequest("", "").andExpect(status().isBadRequest());
    }

    @Test
    void requiresValidToken() throws Exception {
        mvc.perform(get("/api/v1/transactions"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success", is(false)))
                .andExpect(jsonPath("$.message", is("Authentication required")));
        mvc.perform(get("/api/v1/transactions").header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message", is("Invalid or expired token")));
        String tampered = aliceToken.substring(0, aliceToken.length() - 4) + "AAAA";
        mvc.perform(get("/api/v1/transactions").header("Authorization", bearer(tampered)))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/transactions").header("Authorization", "Basic YWxpY2U6eA=="))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void createsAndListsOwnTransactions() throws Exception {
        createTx(aliceToken, 10.50, "SAR", "sa03 8000 0000 6080 1016 7519", null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.counterpartyIban", is(SA_IBAN)))
                .andExpect(jsonPath("$.data.amount", is(10.50)))
                .andExpect(jsonPath("$.data.currency", is("SAR")))
                .andExpect(jsonPath("$.data.reversalOf").value(Matchers.nullValue()))
                .andExpect(jsonPath("$.data.reversedBy").value(Matchers.nullValue()));
        createTx(aliceToken, 3, "AED", AE_IBAN, null).andExpect(status().isCreated());
        list(aliceToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content", hasSize(2)))
                .andExpect(jsonPath("$.data.totalElements", is(2)));
    }

    @Test
    void userCannotSeeOthersTransactions_BOLA() throws Exception {
        String body = createTx(aliceToken, 5, "AED", AE_IBAN, null).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String id = json.readTree(body).get("data").get("id").asText();

        mvc.perform(get("/api/v1/transactions/" + id).header("Authorization", bearer(aliceToken)))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/transactions/" + id).header("Authorization", bearer(bobToken)))
                .andExpect(status().isNotFound());
        list(bobToken).andExpect(jsonPath("$.data.content", hasSize(0)));
    }

    @Test
    void deleteIsScopedToOwner() throws Exception {
        String body = createTx(aliceToken, 5, "JOD", JO_IBAN, null).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String id = json.readTree(body).get("data").get("id").asText();
        String url = "/api/v1/transactions/" + id;

        mvc.perform(delete(url).header("Authorization", bearer(bobToken))).andExpect(status().isNotFound());
        mvc.perform(get(url).header("Authorization", bearer(aliceToken))).andExpect(status().isOk());
        mvc.perform(delete(url)).andExpect(status().isUnauthorized());
        mvc.perform(delete(url).header("Authorization", bearer(aliceToken))).andExpect(status().isOk());
        mvc.perform(get(url).header("Authorization", bearer(aliceToken))).andExpect(status().isNotFound());
        mvc.perform(delete(url).header("Authorization", bearer(aliceToken))).andExpect(status().isNotFound());
    }

    @Test
    void rejectsInvalidInput() throws Exception {
        createTx(aliceToken, 0, "SAR", SA_IBAN, null).andExpect(status().isBadRequest());
        createTx(aliceToken, -5, "SAR", SA_IBAN, null).andExpect(status().isBadRequest());
        createTx(aliceToken, 1.234, "SAR", SA_IBAN, null).andExpect(status().isBadRequest());
        createTx(aliceToken, 5, "XXZ", SA_IBAN, null).andExpect(status().isBadRequest());
        createTx(aliceToken, 5, "sar", SA_IBAN, null).andExpect(status().isBadRequest());
        createTx(aliceToken, 5, "SAR", SA_IBAN_BAD_CHECKSUM, null).andExpect(status().isBadRequest());
        createTx(aliceToken, 5, "SAR", "not-an-iban", null).andExpect(status().isBadRequest());
        createTx(aliceToken, 5, "SAR", SA_IBAN, "short").andExpect(status().isBadRequest());
        list(aliceToken).andExpect(jsonPath("$.data.totalElements", is(0)));
    }

    static String reversalUrl(String id) {
        return "/api/v1/transactions/" + id + "/reversal";
    }

    @Test
    void reversalCreatesLinkedTransaction() throws Exception {
        String body = createTx(aliceToken, 42.10, "AED", AE_IBAN, null).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String id = json.readTree(body).get("data").get("id").asText();

        String revBody = mvc.perform(post(reversalUrl(id)).header("Authorization", bearer(aliceToken)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", Matchers.startsWith("/api/v1/transactions/")))
                .andExpect(jsonPath("$.data.reversalOf", is(id)))
                .andExpect(jsonPath("$.data.reversedBy").value(Matchers.nullValue()))
                .andExpect(jsonPath("$.data.amount", is(42.10)))
                .andExpect(jsonPath("$.data.currency", is("AED")))
                .andExpect(jsonPath("$.data.counterpartyIban", is(AE_IBAN)))
                .andExpect(jsonPath("$.data.description", is("Reversal of " + id)))
                .andReturn().getResponse().getContentAsString();
        String revId = json.readTree(revBody).get("data").get("id").asText();

        mvc.perform(get("/api/v1/transactions/" + id).header("Authorization", bearer(aliceToken)))
                .andExpect(jsonPath("$.data.amount", is(42.10)))
                .andExpect(jsonPath("$.data.reversalOf").value(Matchers.nullValue()))
                .andExpect(jsonPath("$.data.reversedBy", is(revId)));
        list(aliceToken)
                .andExpect(jsonPath("$.data.totalElements", is(2)))
                .andExpect(jsonPath("$.data.content[?(@.id == '" + id + "')].reversedBy", Matchers.contains(revId)));
    }

    @Test
    void reversalRules() throws Exception {
        String body = createTx(aliceToken, 5, "KWD", KW_IBAN, null).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String id = json.readTree(body).get("data").get("id").asText();

        mvc.perform(post(reversalUrl(id)).header("Authorization", bearer(bobToken)))
                .andExpect(status().isNotFound());
        mvc.perform(post(reversalUrl(UUID.randomUUID().toString())).header("Authorization", bearer(aliceToken)))
                .andExpect(status().isNotFound());
        mvc.perform(post(reversalUrl(id))).andExpect(status().isUnauthorized());

        String revBody = mvc.perform(post(reversalUrl(id)).header("Authorization", bearer(aliceToken)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String revId = json.readTree(revBody).get("data").get("id").asText();

        mvc.perform(post(reversalUrl(id)).header("Authorization", bearer(aliceToken)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success", is(false)))
                .andExpect(jsonPath("$.message", is("Transaction has already been reversed")));
        mvc.perform(post(reversalUrl(revId)).header("Authorization", bearer(aliceToken)))
                .andExpect(status().isConflict());

        mvc.perform(delete("/api/v1/transactions/" + id).header("Authorization", bearer(aliceToken)))
                .andExpect(status().isConflict());
        mvc.perform(delete("/api/v1/transactions/" + revId).header("Authorization", bearer(aliceToken)))
                .andExpect(status().isOk());
        mvc.perform(delete("/api/v1/transactions/" + id).header("Authorization", bearer(aliceToken)))
                .andExpect(status().isOk());
    }

    @Test
    void dateRangeAndPagination() throws Exception {
        for (int i = 0; i < 3; i++) {
            createTx(aliceToken, 1 + i, "QAR", QA_IBAN, null).andExpect(status().isCreated());
        }
        list(aliceToken, "size", "2")
                .andExpect(jsonPath("$.data.content", hasSize(2)))
                .andExpect(jsonPath("$.data.totalElements", is(3)))
                .andExpect(jsonPath("$.data.totalPages", is(2)));
        list(aliceToken, "from", "2000-01-01T00:00:00Z", "to", "2001-01-01T00:00:00Z")
                .andExpect(jsonPath("$.data.content", hasSize(0)));
        list(aliceToken, "from", "2030-01-01T00:00:00Z", "to", "2020-01-01T00:00:00Z")
                .andExpect(status().isBadRequest());
        list(aliceToken, "size", "1000").andExpect(status().isBadRequest());
    }

    @Test
    void idempotencyKeyIsOptional() throws Exception {
        createTx(aliceToken, 7, "BHD", BH_IBAN, null).andExpect(status().isCreated());
        createTx(aliceToken, 7, "BHD", BH_IBAN, null).andExpect(status().isCreated());
        list(aliceToken).andExpect(jsonPath("$.data.totalElements", is(2)));
    }

    @Test
    void idempotencyKeyPreventsDuplicates() throws Exception {
        String key = "key-" + UUID.randomUUID();
        createTx(aliceToken, 7, "SAR", SA_IBAN, key).andExpect(status().isCreated());
        createTx(aliceToken, 7, "SAR", SA_IBAN, key).andExpect(status().isOk());
        createTx(aliceToken, 8, "SAR", SA_IBAN, key).andExpect(status().isConflict());
        list(aliceToken).andExpect(jsonPath("$.data.totalElements", is(1)));
        createTx(bobToken, 7, "SAR", SA_IBAN, key).andExpect(status().isCreated());
    }

    @Test
    void duplicateUsernameIsRejected() throws Exception {
        register(alice).andExpect(status().isConflict());
    }

    @Test
    void ibanChecksum() {
        assertTrue(validation.isValidIban(SA_IBAN));
        assertTrue(validation.isValidIban(AE_IBAN));
        assertTrue(validation.isValidIban(JO_IBAN));
        assertTrue(validation.isValidIban(KW_IBAN));
        assertTrue(validation.isValidIban(QA_IBAN));
        assertTrue(validation.isValidIban(BH_IBAN));
        assertFalse(validation.isValidIban(SA_IBAN_BAD_CHECKSUM));
        assertFalse(validation.isValidIban("AE070331234567890123457"));
        assertFalse(validation.isValidIban("SA03 8000 0000 6080 1016 7519"));
    }

    @Test
    void amountRules() {
        assertNull(validation.checkAmount(new BigDecimal("0.01")));
        assertNull(validation.checkAmount(new BigDecimal("10.500")));
        assertNull(validation.checkAmount(new BigDecimal("999999999999.99")));
        assertEquals("must not be null", validation.checkAmount(null));
        assertEquals("must be greater than 0", validation.checkAmount(BigDecimal.ZERO));
        assertEquals("must be greater than 0", validation.checkAmount(new BigDecimal("-5")));
        assertEquals("exceeds maximum allowed amount", validation.checkAmount(new BigDecimal("1000000000000")));
        assertEquals("must have at most 2 decimal places", validation.checkAmount(new BigDecimal("1.234")));
    }

    @Test
    void serviceRejectsInvalidAmountWithoutTheController() {
        UUID anyUser = UUID.randomUUID();
        for (String amount : new String[] {"0", "-1", "1.234", "1000000000000"}) {
            var req = new CreateTransactionRequest(new BigDecimal(amount), "JOD", "test", JO_IBAN);
            var ex = assertThrows(RequestValidationException.class, () -> transactions.create(anyUser, req, null));
            assertTrue(ex.getErrors().containsKey("amount"), amount);
        }
        var noAmount = new CreateTransactionRequest(null, "JOD", "test", JO_IBAN);
        assertThrows(RequestValidationException.class, () -> transactions.create(anyUser, noAmount, null));
    }

    @Test
    void currencyCodes() {
        for (String code : new String[] {"SAR", "AED", "JOD", "KWD", "QAR", "BHD", "OMR"}) {
            assertTrue(validation.isValidCurrency(code), code);
        }
        assertFalse(validation.isValidCurrency("sar"));
        assertFalse(validation.isValidCurrency("XXZ"));
        assertFalse(validation.isValidCurrency("SARR"));
    }

    @Test
    void allFormatErrorsAreReportedTogether() throws Exception {
        createTx(aliceToken, 5, "XXZ", SA_IBAN_BAD_CHECKSUM, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success", is(false)))
                .andExpect(jsonPath("$.message", is("Validation failed")))
                .andExpect(jsonPath("$.errors.currency", is("must be a valid upper-case ISO 4217 currency code")))
                .andExpect(jsonPath("$.errors.counterpartyIban", is("must be a valid IBAN")));
    }

    @Test
    void annotationAndServiceErrorsAreReportedTogether() throws Exception {
        mvc.perform(post("/api/v1/transactions").header("Authorization", bearer(aliceToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("amount", -10, "currency", "XXZ",
                                "description", "", "counterpartyIban", "JO00123"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.amount", is("must be greater than 0")))
                .andExpect(jsonPath("$.errors.description").exists())
                .andExpect(jsonPath("$.errors.currency", is("must be a valid upper-case ISO 4217 currency code")))
                .andExpect(jsonPath("$.errors.counterpartyIban", is("must be a valid IBAN")));
    }

    @Test
    void everyResponseUsesTheEnvelope() throws Exception {
        String body = createTx(aliceToken, 9, "OMR", SA_IBAN, null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.message", is("Transaction created")))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        String url = "/api/v1/transactions/" + json.readTree(body).get("data").get("id").asText();

        mvc.perform(get(url).header("Authorization", bearer(bobToken)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success", is(false)))
                .andExpect(jsonPath("$.message", is("Transaction not found")))
                .andExpect(jsonPath("$.data").doesNotExist());

        mvc.perform(delete(url).header("Authorization", bearer(aliceToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.message", is("Transaction deleted")));

        register(alice)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success", is(false)))
                .andExpect(jsonPath("$.message", is("Username already taken")));

        mvc.perform(post("/api/v1/transactions").header("Authorization", bearer(aliceToken))
                        .contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success", is(false)))
                .andExpect(jsonPath("$.message").exists());

        mvc.perform(get("/api/v1/no-such-endpoint").header("Authorization", bearer(aliceToken)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success", is(false)));

        mvc.perform(get("/api/v1/transactions"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success", is(false)))
                .andExpect(jsonPath("$.message", is("Authentication required")))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    void logSanitizer() {
        assertEquals("SA******************7519", LogSanitizer.maskIban(SA_IBAN));
        assertEquals("JO************************0302", LogSanitizer.maskIban(JO_IBAN));
        assertEquals("a_b", LogSanitizer.clean("a\nb"));
    }
}
