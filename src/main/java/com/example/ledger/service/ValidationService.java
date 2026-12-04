package com.example.ledger.service;

import com.example.ledger.exception.RequestValidationException;
import com.example.ledger.web.dto.CreateTransactionRequest;
import java.math.BigDecimal;
import java.util.Currency;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

@Service
public class ValidationService {

    public static final String MAX_AMOUNT = "999999999999.99";
    public static final int MAX_AMOUNT_DECIMALS = 2;

    private static final BigDecimal MAX_AMOUNT_VALUE = new BigDecimal(MAX_AMOUNT);
    private static final Pattern IBAN_FORMAT = Pattern.compile("^[A-Z]{2}[0-9]{2}[A-Z0-9]{11,30}$");

    public void validate(CreateTransactionRequest req) {
        Map<String, String> errors = findErrors(req);
        if (!errors.isEmpty()) {
            throw new RequestValidationException(errors);
        }
    }

    public Map<String, String> findErrors(CreateTransactionRequest req) {
        Map<String, String> errors = new LinkedHashMap<>();
        String amountError = checkAmount(req.amount());
        if (amountError != null) {
            errors.put("amount", amountError);
        }
        if (req.currency() != null && !isValidCurrency(req.currency())) {
            errors.put("currency", "must be a valid upper-case ISO 4217 currency code");
        }
        if (req.counterpartyIban() != null && !isValidIban(req.counterpartyIban())) {
            errors.put("counterpartyIban", "must be a valid IBAN");
        }
        return errors;
    }

    public String checkAmount(BigDecimal amount) {
        if (amount == null) {
            return "must not be null";
        }
        if (amount.signum() <= 0) {
            return "must be greater than 0";
        }
        if (amount.compareTo(MAX_AMOUNT_VALUE) > 0) {
            return "exceeds maximum allowed amount";
        }
        if (amount.stripTrailingZeros().scale() > MAX_AMOUNT_DECIMALS) {
            return "must have at most " + MAX_AMOUNT_DECIMALS + " decimal places";
        }
        return null;
    }

    public boolean isValidCurrency(String code) {
        if (code.length() != 3 || !code.equals(code.toUpperCase())) {
            return false;
        }
        try {
            Currency.getInstance(code);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    public boolean isValidIban(String iban) {
        if (!IBAN_FORMAT.matcher(iban).matches()) {
            return false;
        }
        String rearranged = iban.substring(4) + iban.substring(0, 4);
        int remainder = 0;
        for (int i = 0; i < rearranged.length(); i++) {
            int value = Character.digit(rearranged.charAt(i), 36);
            remainder = value > 9 ? (remainder * 100 + value) % 97 : (remainder * 10 + value) % 97;
        }
        return remainder == 1;
    }
}
