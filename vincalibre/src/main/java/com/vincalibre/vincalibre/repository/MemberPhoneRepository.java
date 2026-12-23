package com.vincalibre.vincalibre.repository;

import com.vincalibre.vincalibre.exception.BusinessRuleException;
import java.security.SecureRandom;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Stores member phone numbers encrypted with MySQL's {@code AES_ENCRYPT} (aes-256-cbc, set for every
 * pooled connection in application.properties).
 *
 * <p>{@code user_account.phone_encrypted} holds a random 16-byte IV followed by the ciphertext, so equal
 * numbers look different in the table. The key is a bind parameter from the application's configuration
 * and is never stored in the database.
 */
@Repository
public class MemberPhoneRepository {

    private static final int IV_BYTES = 16;

    private final NamedParameterJdbcTemplate jdbc;
    private final String key;
    private final SecureRandom random = new SecureRandom();

    public MemberPhoneRepository(NamedParameterJdbcTemplate jdbc, @Value("${vincalibre.phone-key:}") String key) {
        this.jdbc = jdbc;
        this.key = key;
    }

    /** Empty when no number is stored, or when it cannot be decrypted with the configured key. */
    public Optional<String> find(Integer accountId) {
        if (key.isBlank()) {
            return Optional.empty();
        }
        String sql = """
                SELECT CONVERT(AES_DECRYPT(SUBSTRING(phone_encrypted, 17),
                                           UNHEX(SHA2(:key, 256)),
                                           LEFT(phone_encrypted, 16)) USING utf8mb4) AS phone
                  FROM user_account
                 WHERE account_id = :accountId
                   AND phone_encrypted IS NOT NULL
                """;
        return jdbc.query(sql, new MapSqlParameterSource()
                        .addValue("key", key)
                        .addValue("accountId", accountId), rs -> rs.next()
                        ? Optional.ofNullable(rs.getString("phone")) : Optional.empty());
    }

    public void save(Integer accountId, String phone) {
        if (key.isBlank()) {
            throw new BusinessRuleException("Phone numbers cannot be saved until PHONE_ENCRYPTION_KEY is configured.");
        }
        byte[] iv = new byte[IV_BYTES];
        random.nextBytes(iv);
        String sql = """
                UPDATE user_account
                   SET phone_encrypted = CONCAT(:iv, AES_ENCRYPT(:phone, UNHEX(SHA2(:key, 256)), :iv))
                 WHERE account_id = :accountId
                """;
        jdbc.update(sql, new MapSqlParameterSource()
                .addValue("iv", iv)
                .addValue("phone", phone)
                .addValue("key", key)
                .addValue("accountId", accountId));
    }

    public void clear(Integer accountId) {
        jdbc.update("UPDATE user_account SET phone_encrypted = NULL WHERE account_id = :accountId",
                new MapSqlParameterSource("accountId", accountId));
    }
}
