package com.supportplatform.core.modules.billing;

import com.supportplatform.core.modules.billing.dto.request.MeterVoiceCallRequestDto;
import com.supportplatform.core.modules.billing.entity.CreditLedgerEntryEntity;
import com.supportplatform.core.modules.billing.entity.CreditWalletEntity;
import com.supportplatform.core.modules.billing.repository.CreditLedgerEntryRepository;
import com.supportplatform.core.modules.billing.repository.CreditWalletRepository;
import com.supportplatform.core.modules.billing.service.VoiceCreditMeteringService;
import com.supportplatform.core.modules.tenant.repository.OrganizationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VoiceCreditMeteringServiceTest {

    @Mock
    private CreditWalletRepository walletRepository;
    @Mock
    private CreditLedgerEntryRepository ledgerRepository;
    @Mock
    private OrganizationRepository organizationRepository;

    private VoiceCreditMeteringService service;

    @BeforeEach
    void setUp() {
        service = new VoiceCreditMeteringService(walletRepository, ledgerRepository, organizationRepository);
    }

    @Test
    void shouldCalculateExactProRataVoiceCredits() {
        assertThat(service.calculateProRataCredits(0)).isEqualByComparingTo("0.00");
        assertThat(service.calculateProRataCredits(15)).isEqualByComparingTo("0.25");
        assertThat(service.calculateProRataCredits(45)).isEqualByComparingTo("0.75");
        assertThat(service.calculateProRataCredits(60)).isEqualByComparingTo("1.00");
        assertThat(service.calculateProRataCredits(90)).isEqualByComparingTo("1.50");
        assertThat(service.calculateProRataCredits(130)).isEqualByComparingTo("2.17");
    }

    @Test
    void shouldDebitExactProRataCreditsAndWriteLedgerEntry() {
        UUID orgId = UUID.randomUUID();
        UUID walletId = UUID.randomUUID();
        CreditWalletEntity wallet = CreditWalletEntity.builder()
                .id(walletId)
                .organizationId(orgId)
                .availableCredits(new BigDecimal("500.00"))
                .reservedCredits(BigDecimal.ZERO)
                .lifetimeGrantedCredits(new BigDecimal("500.00"))
                .lifetimeConsumedCredits(BigDecimal.ZERO)
                .build();

        when(walletRepository.findByOrganizationIdForUpdate(orgId)).thenReturn(Optional.of(wallet));
        when(ledgerRepository.existsByIdempotencyKey("voice_call:call-90s")).thenReturn(false);

        var result = service.meterVoiceCall(MeterVoiceCallRequestDto.builder()
                .organizationId(orgId)
                .callSessionId("call-90s")
                .connectedSeconds(90L)
                .idempotencyKey("voice_call:call-90s")
                .channel("TELEPHONE_CALL")
                .build());

        assertThat(result.getCreditsCharged()).isEqualByComparingTo("1.50");
        assertThat(result.getBalanceAfter()).isEqualByComparingTo("498.50");
        assertThat(result.isIdempotentReplay()).isFalse();
        assertThat(wallet.getAvailableCredits()).isEqualByComparingTo("498.50");
        assertThat(wallet.getLifetimeConsumedCredits()).isEqualByComparingTo("1.50");

        ArgumentCaptor<CreditLedgerEntryEntity> captor = ArgumentCaptor.forClass(CreditLedgerEntryEntity.class);
        verify(ledgerRepository).save(captor.capture());
        assertThat(captor.getValue().getCreditDelta()).isEqualByComparingTo("-1.50");
        assertThat(captor.getValue().getUsageCategory()).isEqualTo("VOICE_MINUTE");
    }

    @Test
    void shouldBeIdempotentOnDuplicateMeteringCall() {
        UUID orgId = UUID.randomUUID();
        CreditWalletEntity wallet = CreditWalletEntity.builder()
                .id(UUID.randomUUID())
                .organizationId(orgId)
                .availableCredits(new BigDecimal("498.50"))
                .lifetimeConsumedCredits(new BigDecimal("1.50"))
                .build();

        when(walletRepository.findByOrganizationIdForUpdate(orgId)).thenReturn(Optional.of(wallet));
        when(ledgerRepository.existsByIdempotencyKey("voice_call:call-90s")).thenReturn(true);

        var result = service.meterVoiceCall(MeterVoiceCallRequestDto.builder()
                .organizationId(orgId)
                .callSessionId("call-90s")
                .connectedSeconds(90L)
                .idempotencyKey("voice_call:call-90s")
                .build());

        assertThat(result.isIdempotentReplay()).isTrue();
        assertThat(result.getBalanceAfter()).isEqualByComparingTo("498.50");
        verify(walletRepository, never()).save(any());
        verify(ledgerRepository, never()).save(any());
    }
}
