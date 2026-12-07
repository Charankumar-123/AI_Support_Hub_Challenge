package com.supportplatform.core.modules.billing.controller;

import com.supportplatform.core.global.dto.response.APIResponse;
import com.supportplatform.core.global.dto.response.ApiSuccess;
import com.supportplatform.core.global.dto.response.PagedResponse;
import com.supportplatform.core.global.dto.response.Response;
import com.supportplatform.core.modules.billing.dto.request.UpsertCreditPackRequestDto;
import com.supportplatform.core.modules.billing.dto.request.UpsertCreditRateCardRequestDto;
import com.supportplatform.core.modules.billing.dto.request.UpsertSubscriptionPlanRequestDto;
import com.supportplatform.core.modules.billing.dto.response.AdminBillingCatalogDtos.AdminCreditPackDto;
import com.supportplatform.core.modules.billing.dto.response.AdminBillingCatalogDtos.AdminPlanDto;
import com.supportplatform.core.modules.billing.dto.response.AdminBillingCatalogDtos.AdminRateCardDto;
import com.supportplatform.core.modules.billing.dto.response.AdminBillingCatalogDtos.PaymentTransactionSummaryDto;
import com.supportplatform.core.modules.billing.service.PlatformBillingCatalogService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/platform/billing")
@RequiredArgsConstructor
public class PlatformBillingCatalogController {

    private final PlatformBillingCatalogService catalogService;

    @GetMapping("/plans")
    @PreAuthorize("hasAuthority('FUNC_PLAN_CATALOG_VIEW') or hasAuthority('FUNC_PLAN_CATALOG_MANAGE')")
    public ResponseEntity<APIResponse<List<AdminPlanDto>>> listPlans() {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Subscription plans loaded.", HttpStatus.OK, catalogService.listAllPlans())));
    }

    @RequestMapping(value = "/plans", method = {RequestMethod.POST, RequestMethod.PUT})
    @PreAuthorize("hasAuthority('FUNC_PLAN_CATALOG_MANAGE')")
    public ResponseEntity<APIResponse<AdminPlanDto>> upsertPlan(@Valid @RequestBody UpsertSubscriptionPlanRequestDto req) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Subscription plan saved.", HttpStatus.OK, catalogService.upsertPlan(req))));
    }

    @GetMapping("/credit-packs")
    @PreAuthorize("hasAuthority('FUNC_PLAN_CATALOG_VIEW') or hasAuthority('FUNC_CREDIT_PACK_MANAGE')")
    public ResponseEntity<APIResponse<List<AdminCreditPackDto>>> listCreditPacks() {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Credit top-up packs loaded.", HttpStatus.OK, catalogService.listAllCreditPacks())));
    }

    @RequestMapping(value = "/credit-packs", method = {RequestMethod.POST, RequestMethod.PUT})
    @PreAuthorize("hasAuthority('FUNC_CREDIT_PACK_MANAGE')")
    public ResponseEntity<APIResponse<AdminCreditPackDto>> upsertCreditPack(@Valid @RequestBody UpsertCreditPackRequestDto req) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Credit pack saved.", HttpStatus.OK, catalogService.upsertCreditPack(req))));
    }

    @GetMapping("/rate-cards")
    @PreAuthorize("hasAuthority('FUNC_PLAN_CATALOG_VIEW') or hasAuthority('FUNC_CREDIT_RATE_CARD_MANAGE')")
    public ResponseEntity<APIResponse<List<AdminRateCardDto>>> listRateCards() {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Credit rate cards loaded.", HttpStatus.OK, catalogService.listAllRateCards())));
    }

    @PutMapping("/rate-cards/{usageCategory}")
    @PreAuthorize("hasAuthority('FUNC_CREDIT_RATE_CARD_MANAGE')")
    public ResponseEntity<APIResponse<AdminRateCardDto>> updateRateCard(
            @PathVariable String usageCategory,
            @Valid @RequestBody UpsertCreditRateCardRequestDto req) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Credit rate card updated.", HttpStatus.OK,
                catalogService.updateRateCard(usageCategory, req))));
    }

    @GetMapping("/transactions")
    @PreAuthorize("hasAuthority('FUNC_BILLING_TRANSACTION_VIEW')")
    public ResponseEntity<APIResponse<PagedResponse<PaymentTransactionSummaryDto>>> listTransactions(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Payment transactions loaded.", HttpStatus.OK,
                catalogService.listTransactions(page, size))));
    }
}
