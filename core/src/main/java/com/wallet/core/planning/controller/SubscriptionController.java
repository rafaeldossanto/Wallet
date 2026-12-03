package com.wallet.core.planning.controller;

import com.wallet.core.planning.dto.AnnualSubscriptionRequest;
import com.wallet.core.planning.dto.AnnualSubscriptionResponse;
import com.wallet.core.planning.dto.SubscriptionsResponse;
import com.wallet.core.planning.service.SubscriptionService;
import com.wallet.core.shared.security.CurrentUserId;
import com.wallet.core.shared.web.Bulkheads;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/internal/subscriptions")
@RequiredArgsConstructor
public class SubscriptionController {

    private final SubscriptionService service;
    private final Bulkheads bulkheads;

    /** Decrypts six months of card purchases to find what repeats: behind the screens bulkhead. */
    @GetMapping
    public SubscriptionsResponse list(@CurrentUserId UUID userId) {
        return bulkheads.screens().run(userId, () -> service.list(userId));
    }

    /** "Not a subscription": the monthly one is not listed again. */
    @PostMapping("/hidden/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void hide(@CurrentUserId UUID userId, @PathVariable String id) {
        service.hide(userId, id);
    }

    /** Takes back {@link #hide}. */
    @DeleteMapping("/hidden/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unhide(@CurrentUserId UUID userId, @PathVariable String id) {
        service.unhide(userId, id);
    }

    /** Marks a card purchase from the statement as an annual plan. */
    @PostMapping("/annual")
    @ResponseStatus(HttpStatus.CREATED)
    public AnnualSubscriptionResponse markAnnual(@CurrentUserId UUID userId,
                                                 @Valid @RequestBody AnnualSubscriptionRequest request) {
        return service.markAnnual(userId, request.transactionId());
    }

    @DeleteMapping("/annual/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unmarkAnnual(@CurrentUserId UUID userId, @PathVariable String id) {
        service.unmarkAnnual(userId, id);
    }
}
