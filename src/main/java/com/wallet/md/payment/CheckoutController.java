package com.wallet.md.payment;

import com.wallet.md.application.dto.response.ApiResponse;
import com.wallet.md.presentation.utils.AuthUtils;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/payments")
public class CheckoutController {
    public record CreateRequest(String planCode) {}
    private final CheckoutService checkout;
    private final PlanCatalog plans;

    public CheckoutController(CheckoutService checkout, PlanCatalog plans) {
        this.checkout = checkout;
        this.plans = plans;
    }

    @GetMapping("/plans")
    public ResponseEntity<?> plans() { return ResponseEntity.ok(ApiResponse.success(plans.available())); }

    @GetMapping("/access")
    public ResponseEntity<?> access(@AuthenticationPrincipal UserDetails user) {
        return ResponseEntity.ok(ApiResponse.success(checkout.access(AuthUtils.extractUserId(user))));
    }

    @PostMapping("/checkout")
    public ResponseEntity<?> create(@AuthenticationPrincipal UserDetails user, @RequestBody CreateRequest request) {
        if (request == null || request.planCode() == null) throw new IllegalArgumentException("Plano obrigatório");
        return ResponseEntity.ok(ApiResponse.success(checkout.create(AuthUtils.extractUserId(user), request.planCode())));
    }

    @PostMapping("/return")
    public ResponseEntity<?> confirm(@AuthenticationPrincipal UserDetails user, @RequestParam String sessionId) {
        return ResponseEntity.ok(ApiResponse.success(checkout.confirm(AuthUtils.extractUserId(user), sessionId)));
    }
}
