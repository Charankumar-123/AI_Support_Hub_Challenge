package com.supportplatform.core.modules.workspace;

import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.modules.workspace.entity.TicketAccessTokenEntity;
import com.supportplatform.core.modules.workspace.repository.TicketAccessTokenRepository;
import com.supportplatform.core.modules.workspace.service.TicketAccessTokenService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TicketAccessTokenAndOtpPortalTest {

    @Test
    void issuesHashedUnguessableExpiringTokensAndRejectsExpiredOrInvalidTokens() {
        TicketAccessTokenRepository repo = mock(TicketAccessTokenRepository.class);
        when(repo.save(any())).thenAnswer(i -> i.getArgument(0));

        TicketAccessTokenService service = new TicketAccessTokenService(repo);
        UUID ticketId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();

        String rawToken = service.issueTrackingLinkToken(ticketId, customerId);
        assertThat(rawToken).startsWith("tkt_");
        assertThat(rawToken.length()).isGreaterThan(35);

        ArgumentCaptor<TicketAccessTokenEntity> savedCaptor = ArgumentCaptor.forClass(TicketAccessTokenEntity.class);
        verify(repo).save(savedCaptor.capture());
        TicketAccessTokenEntity saved = savedCaptor.getValue();
        // Raw plaintext token must NEVER be persisted
        assertThat(saved.getTokenHash()).isNotEqualTo(rawToken);
        assertThat(saved.getTokenHash()).hasSize(64);
        assertThat(saved.getExpiresAt()).isAfter(Instant.now().plus(Duration.ofHours(70)));

        // Valid token resolves cleanly
        when(repo.findByTokenHashAndRevokedFalse(saved.getTokenHash())).thenReturn(Optional.of(saved));
        var validated = service.requireValidToken(rawToken);
        assertThat(validated.ticketId()).isEqualTo(ticketId);
        assertThat(validated.customerId()).isEqualTo(customerId);

        // Expired token rejected with 401
        saved.setExpiresAt(Instant.now().minusSeconds(60));
        assertThatThrownBy(() -> service.requireValidToken(rawToken))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getHttpStatus()).isEqualTo(HttpStatus.UNAUTHORIZED));

        // Missing or spoofed token rejected with 401
        assertThatThrownBy(() -> service.requireValidToken(null))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getHttpStatus()).isEqualTo(HttpStatus.UNAUTHORIZED));
        assertThatThrownBy(() -> service.requireValidToken("TKT-10042"))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getHttpStatus()).isEqualTo(HttpStatus.UNAUTHORIZED));
    }
}
