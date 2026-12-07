package com.supportplatform.core.modules.tenant;

import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.modules.tenant.entity.OrganizationEntity;
import com.supportplatform.core.modules.tenant.entity.TenantPhoneNumberEntity;
import com.supportplatform.core.modules.tenant.repository.OrganizationRepository;
import com.supportplatform.core.modules.tenant.repository.TenantPhoneNumberRepository;
import com.supportplatform.core.modules.tenant.service.TenantPhoneRoutingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TenantPhoneRoutingServiceTest {

    @Mock private TenantPhoneNumberRepository phoneNumberRepository;
    @Mock private OrganizationRepository organizationRepository;

    private TenantPhoneRoutingService service;

    @BeforeEach
    void setUp() {
        service = new TenantPhoneRoutingService(phoneNumberRepository, organizationRepository);
    }

    @Test
    void shouldNormalizeAndRejectInvalidE164Numbers() {
        assertThat(service.normalizeAndValidateE164("+1 (415) 555-0101")).isEqualTo("+14155550101");
        assertThat(service.normalizeAndValidateE164("whatsapp:+91 80456 70001")).isEqualTo("+918045670001");
        assertThatThrownBy(() -> service.normalizeAndValidateE164("9876543210"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("E.164");
    }

    @Test
    void shouldRejectPhoneNumberAlreadyOwnedByAnotherOrganization() {
        UUID orgA = UUID.randomUUID();
        UUID orgB = UUID.randomUUID();

        when(phoneNumberRepository.findByOrganizationIdAndChannelType(orgB, "TELEPHONE_CALL")).thenReturn(List.of());
        when(phoneNumberRepository.findById("+14155550101")).thenReturn(Optional.of(
                TenantPhoneNumberEntity.builder()
                        .phoneNumberE164("+14155550101")
                        .organizationId(orgA)
                        .tenantKey("acme")
                        .build()));

        assertThatThrownBy(() -> service.syncChannelPhoneNumber(orgB, "TELEPHONE_CALL", "+14155550101", "TWILIO", true))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getHttpStatus())
                .isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void shouldSyncAndResolveTenantPhoneNumber() {
        UUID orgId = UUID.randomUUID();
        when(phoneNumberRepository.findByOrganizationIdAndChannelType(orgId, "TELEPHONE_CALL")).thenReturn(List.of());
        when(phoneNumberRepository.findById("+918045670001")).thenReturn(Optional.empty());
        when(organizationRepository.findById(orgId)).thenReturn(Optional.of(
                OrganizationEntity.builder().id(orgId).tenantKey("eoxys").build()));

        String normalized = service.syncChannelPhoneNumber(orgId, "TELEPHONE_CALL", "+91 80456-70001", "TWILIO", true);
        assertThat(normalized).isEqualTo("+918045670001");
        verify(phoneNumberRepository).save(any(TenantPhoneNumberEntity.class));
    }
}
