package com.supportplatform.core.modules.iam;

import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.modules.iam.entity.RefreshTokenEntity;
import com.supportplatform.core.modules.iam.repository.RefreshTokenRepository;
import com.supportplatform.core.modules.iam.service.RefreshTokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceTest {

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @InjectMocks
    private RefreshTokenService refreshTokenService;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(refreshTokenService, "refreshTokenDays", 7L);
    }

    @Test
    void shouldRotateValidTokenAndRevokePreviousToken() {
        UUID familyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        RefreshTokenEntity existing = RefreshTokenEntity.builder()
                .id(UUID.randomUUID())
                .tokenHash("existing_hash")
                .tokenFamilyId(familyId)
                .userId(userId)
                .userScope("PLATFORM")
                .email("superadmin@edesk.io")
                .expiresAt(Instant.now().plus(5, ChronoUnit.DAYS))
                .build();

        when(refreshTokenRepository.findByTokenHash(anyString())).thenReturn(Optional.of(existing));

        var rotated = refreshTokenService.rotateToken("raw_token_sample");

        assertThat(rotated.newRawToken()).isNotBlank();
        assertThat(rotated.entity().getTokenFamilyId()).isEqualTo(familyId);
        assertThat(existing.getRevokedAt()).isNotNull();
        assertThat(existing.getReplacedByTokenId()).isEqualTo(rotated.entity().getId());
    }

    @Test
    void shouldRevokeEntireTokenFamilyWhenRevokedTokenIsReplayed() {
        UUID familyId = UUID.randomUUID();
        RefreshTokenEntity alreadyRevoked = RefreshTokenEntity.builder()
                .id(UUID.randomUUID())
                .tokenHash("replayed_hash")
                .tokenFamilyId(familyId)
                .userId(UUID.randomUUID())
                .userScope("PLATFORM")
                .email("superadmin@edesk.io")
                .expiresAt(Instant.now().plus(5, ChronoUnit.DAYS))
                .revokedAt(Instant.now().minus(1, ChronoUnit.MINUTES))
                .build();

        when(refreshTokenRepository.findByTokenHash(anyString())).thenReturn(Optional.of(alreadyRevoked));
        when(refreshTokenRepository.revokeEntireFamily(eq(familyId), any(Instant.class))).thenReturn(2);

        assertThatThrownBy(() -> refreshTokenService.rotateToken("stolen_old_token"))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getHttpStatus())
                .isEqualTo(HttpStatus.UNAUTHORIZED);

        verify(refreshTokenRepository).revokeEntireFamily(eq(familyId), any(Instant.class));
    }
}
