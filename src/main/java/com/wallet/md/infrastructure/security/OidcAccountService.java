package com.wallet.md.infrastructure.security;

import com.wallet.md.application.dto.request.RegisterRequest;
import com.wallet.md.application.usecase.usuario.RegisterUsuarioUseCase;
import com.wallet.md.domain.exception.DuplicateResourceException;
import com.wallet.md.infrastructure.persistence.repository.JpaUsuarioRepository;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@RequiredArgsConstructor
public class OidcAccountService {
    private final JdbcTemplate jdbc;
    private final RegisterUsuarioUseCase register;
    private final JpaUsuarioRepository usuarios;
    private final CustomUserDetailsService userDetails;
    private final PlatformTransactionManager transactionManager;

    public UsernamePasswordAuthenticationToken authenticate(Jwt jwt) {
        String issuer = jwt.getIssuer().toString();
        String subject = jwt.getSubject();
        Long id = findIdentity(issuer, subject);
        if (id == null) {
            try {
                id = new TransactionTemplate(transactionManager).execute(status -> linkNewAccount(jwt, issuer, subject));
            } catch (DataIntegrityViolationException | DuplicateResourceException exception) {
                id = findIdentity(issuer, subject);
            }
        }
        if (id == null) {
            throw invalidAccount();
        }
        var principal = userDetails.loadUserById(id);
        if (!principal.isEnabled()) {
            throw invalidAccount();
        }
        return UsernamePasswordAuthenticationToken.authenticated(principal, jwt, principal.getAuthorities());
    }

    private Long linkNewAccount(Jwt jwt, String issuer, String subject) {
        var linked = findIdentity(issuer, subject);
        if (linked != null) {
            return linked;
        }
        String email = jwt.getClaimAsString("email");
        if (!Boolean.TRUE.equals(jwt.getClaimAsBoolean("email_verified")) || email == null
                || email.isBlank() || email.length() > 255) {
            throw invalidAccount();
        }
        email = email.trim().toLowerCase(Locale.ROOT);
        String name = jwt.getClaimAsString("name");
        if (name == null || name.isBlank()) {
            name = jwt.getClaimAsString("preferred_username");
        }
        if (name == null || name.isBlank()) {
            throw invalidAccount();
        }
        register.execute(new RegisterRequest(name.substring(0, Math.min(200, name.length())),
                email, UUID.randomUUID().toString()));
        long id = usuarios.findByEmail(email).orElseThrow().getId();
        jdbc.update("INSERT INTO usuario_identidade_oidc (emissor, subject, usuario_id) VALUES (?, ?, ?)",
                issuer, subject, id);
        return id;
    }

    private Long findIdentity(String issuer, String subject) {
        return jdbc.queryForList("SELECT usuario_id FROM usuario_identidade_oidc WHERE emissor = ? AND subject = ?",
                Long.class, issuer, subject).stream().findFirst().orElse(null);
    }

    private OAuth2AuthenticationException invalidAccount() {
        return new OAuth2AuthenticationException(new OAuth2Error("invalid_token"),
                "Identidade sem vínculo habilitado no InvestWallet");
    }
}
